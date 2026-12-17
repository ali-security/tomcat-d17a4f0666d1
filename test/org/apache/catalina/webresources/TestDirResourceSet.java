/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.catalina.webresources;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import org.apache.catalina.WebResource;
import org.apache.catalina.WebResourceLockSet.ResourceLock;
import org.apache.catalina.WebResourceRoot;
import org.apache.catalina.WebResourceSet;
import org.apache.catalina.startup.ExpandWar;
import org.apache.catalina.startup.TomcatBaseTest;

public class TestDirResourceSet extends AbstractTestResourceSet {

    private static Path tempDir;
    private static File dir1;

    @BeforeClass
    public static void before() throws IOException {
        tempDir = Files.createTempDirectory("test", new FileAttribute[0]);
        dir1 = new File(tempDir.toFile(), "dir1");
        TomcatBaseTest.recursiveCopy(new File("test/webresources/dir1").toPath(), dir1.toPath());
    }

    @AfterClass
    public static void after() {
        ExpandWar.delete(tempDir.toFile());
    }


    @Override
    public WebResourceRoot getWebResourceRoot() {
        TesterWebResourceRoot root = new TesterWebResourceRoot();
        WebResourceSet webResourceSet =
                new DirResourceSet(root, "/", getBaseDir().getAbsolutePath(), "/");
        webResourceSet.setReadOnly(false);
        root.setMainResources(webResourceSet);
        return root;
    }

    @Override
    protected boolean isWriteable() {
        return true;
    }

    @Override
    public File getBaseDir() {
        return dir1;
    }

    @Override
    @Test
    public void testNoArgConstructor() {
        @SuppressWarnings("unused")
        Object obj = new DirResourceSet();
    }

    @Override
    protected String getNewDirName() {
        return "test-dir-01";
    }

    @Override
    protected String getNewFileNameNull() {
        return "test-null-01";
    }

    @Override
    protected String getNewFileName() {
        return "test-file-01";
    }


    /*
     * A write in progress for a path must block concurrent reads of the same
     * path, including reads that use a different case for the path (as is
     * possible on a case insensitive file system) - CVE-2024-50379.
     */
    @Test
    public void testReadBlockedByWriteLockOfCaseVariant() throws Exception {
        final DirResourceSet drs = createLockingDirResourceSet();

        ResourceLock writeLock = drs.lockForWrite("/test-lock-01.JSP");
        final AtomicBoolean readComplete = new AtomicBoolean(false);
        Thread reader = new Thread() {
            @Override
            public void run() {
                drs.getResource("/./TEST-lock-01.jsp");
                readComplete.set(true);
            }
        };
        try {
            reader.start();
            reader.join(1000);
            Assert.assertTrue("Read completed while the write lock was held",
                    reader.isAlive());
            Assert.assertFalse(readComplete.get());
        } finally {
            drs.unlockForWrite(writeLock);
        }
        reader.join(10000);
        Assert.assertFalse(reader.isAlive());
        Assert.assertTrue(readComplete.get());
    }


    /*
     * A read in progress for a path must block concurrent writes to the same
     * path, including writes that use a different case for the path -
     * CVE-2024-50379.
     */
    @Test
    public void testWriteBlockedByReadLockOfCaseVariant() throws Exception {
        final DirResourceSet drs = createLockingDirResourceSet();

        ResourceLock readLock = drs.lockForRead("/TEST-LOCK-02.jsp");
        final AtomicBoolean writeResult = new AtomicBoolean(false);
        Thread writer = new Thread() {
            @Override
            public void run() {
                writeResult.set(drs.write("/test-lock-02.jsp",
                        new ByteArrayInputStream("<%= 1 %>".getBytes()), false));
            }
        };
        try {
            writer.start();
            writer.join(1000);
            Assert.assertTrue("Write completed while the read lock was held",
                    writer.isAlive());
            Assert.assertFalse(new File(getBaseDir(), "test-lock-02.jsp").exists());
        } finally {
            drs.unlockForRead(readLock);
        }
        writer.join(10000);
        Assert.assertFalse(writer.isAlive());
        Assert.assertTrue(writeResult.get());
        Assert.assertTrue(new File(getBaseDir(), "test-lock-02.jsp").isFile());

        // Delete must also be performed under the write lock
        final WebResource resource = drs.getResource("/test-lock-02.jsp");
        Assert.assertTrue(resource.isFile());
        readLock = drs.lockForRead("/Test-Lock-02.JSP");
        final AtomicBoolean deleteResult = new AtomicBoolean(false);
        Thread deleter = new Thread() {
            @Override
            public void run() {
                deleteResult.set(resource.delete());
            }
        };
        try {
            deleter.start();
            deleter.join(1000);
            Assert.assertTrue("Delete completed while the read lock was held",
                    deleter.isAlive());
            Assert.assertTrue(new File(getBaseDir(), "test-lock-02.jsp").exists());
        } finally {
            drs.unlockForRead(readLock);
        }
        deleter.join(10000);
        Assert.assertFalse(deleter.isAlive());
        Assert.assertTrue(deleteResult.get());
        Assert.assertFalse(new File(getBaseDir(), "test-lock-02.jsp").exists());
    }


    /*
     * Locks for unrelated paths must not block each other.
     */
    @Test
    public void testLocksForDifferentPathsIndependent() throws Exception {
        final DirResourceSet drs = createLockingDirResourceSet();

        ResourceLock writeLock = drs.lockForWrite("/test-lock-03a.jsp");
        final AtomicBoolean readComplete = new AtomicBoolean(false);
        Thread reader = new Thread() {
            @Override
            public void run() {
                drs.getResource("/test-lock-03b.jsp");
                readComplete.set(true);
            }
        };
        try {
            reader.start();
            reader.join(10000);
            Assert.assertFalse(reader.isAlive());
            Assert.assertTrue(readComplete.get());
        } finally {
            drs.unlockForWrite(writeLock);
        }
    }


    private DirResourceSet createLockingDirResourceSet() {
        TesterWebResourceRoot root = new TesterWebResourceRoot();
        DirResourceSet drs =
                new DirResourceSet(root, "/", getBaseDir().getAbsolutePath(), "/");
        drs.setReadOnly(false);
        root.setMainResources(drs);
        return drs;
    }
}
