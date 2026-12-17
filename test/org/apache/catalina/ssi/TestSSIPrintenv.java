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
package org.apache.catalina.ssi;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import org.junit.Assert;
import org.junit.Test;

public class TestSSIPrintenv {

    private static final long LAST_MODIFIED = 60 * 60 * 24 * 1000;


    /*
     * CVE-2019-0221. The output of the printenv command must be encoded so
     * that a variable value controlled by the client (e.g. the query string)
     * can not be used to inject markup into the generated page.
     */
    @Test
    public void testValueIsEntityEncoded() throws Exception {
        SSIExternalResolver r = new TesterSSIExternalResolver();
        r.setVariableValue("QUERY_STRING_UNESCAPED",
                "<script>alert(\"xss\")</script>&");
        SSIMediator mediator = new SSIMediator(r, LAST_MODIFIED);

        String result = doPrintenv(mediator);

        Assert.assertFalse(result, result.contains("<script>"));
        Assert.assertFalse(result, result.contains("</script>"));
        Assert.assertTrue(result, result.contains(
                "QUERY_STRING_UNESCAPED=&lt;script&gt;alert(&quot;xss&quot;)" +
                "&lt;/script&gt;&amp;\n"));
    }


    @Test
    public void testPlainValueUnchanged() throws Exception {
        SSIExternalResolver r = new TesterSSIExternalResolver();
        r.setVariableValue("FOO", "bar");
        SSIMediator mediator = new SSIMediator(r, LAST_MODIFIED);

        String result = doPrintenv(mediator);

        Assert.assertTrue(result, result.contains("FOO=bar\n"));
    }


    private static String doPrintenv(SSIMediator mediator) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        SSIPrintenv printenv = new SSIPrintenv();
        printenv.process(mediator, "printenv", new String[0], new String[0], pw);
        pw.flush();
        return sw.toString();
    }


    /**
     * Minimal implementation that provides the bare essentials required for
     * the unit tests.
     */
    private static class TesterSSIExternalResolver
            implements SSIExternalResolver {

        private Map<String,String> variables = new HashMap<>();

        @Override
        public void addVariableNames(Collection<String> variableNames) {
            variableNames.addAll(variables.keySet());
        }

        @Override
        public String getVariableValue(String name) {
            return variables.get(name);
        }

        @Override
        public void setVariableValue(String name, String value) {
            variables.put(name, value);
        }

        @Override
        public Date getCurrentDate() {
            return null;
        }

        @Override
        public long getFileSize(String path, boolean virtual)
                throws IOException {
            return 0;
        }

        @Override
        public long getFileLastModified(String path, boolean virtual)
                throws IOException {
            return 0;
        }

        @Override
        public String getFileText(String path, boolean virtual)
                throws IOException {
            return null;
        }

        @Override
        public void log(String message, Throwable throwable) {
            // NO-OP
        }
    }
}
