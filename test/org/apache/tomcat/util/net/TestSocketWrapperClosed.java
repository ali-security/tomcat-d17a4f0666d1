/*
 *  Licensed to the Apache Software Foundation (ASF) under one or more
 *  contributor license agreements.  See the NOTICE file distributed with
 *  this work for additional information regarding copyright ownership.
 *  The ASF licenses this file to You under the Apache License, Version 2.0
 *  (the "License"); you may not use this file except in compliance with
 *  the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
package org.apache.tomcat.util.net;

import java.nio.channels.AsynchronousSocketChannel;
import java.nio.channels.SelectionKey;
import java.nio.channels.SocketChannel;
import java.util.Collections;
import java.util.Set;

import org.junit.Assert;
import org.junit.Test;

import org.apache.tomcat.util.net.AbstractEndpoint.Handler;

/**
 * Channels are cached and re-used for new connections once the connection
 * they were used for has been closed. A socket wrapper for a closed
 * connection must continue to report that it is closed even when the
 * underlying channel has been re-used for a new connection else, for example,
 * the processing of an async timeout for the old connection may write to the
 * new connection.
 */
public class TestSocketWrapperClosed {

    @Test
    public void testNioWrapperClosedAfterChannelReuse() throws Exception {
        NioEndpoint endpoint = new NioEndpoint();
        endpoint.setHandler(new TesterHandler<NioChannel>());
        NioEndpoint.Poller poller = endpoint.new Poller();

        SocketChannel sc1 = SocketChannel.open();
        SocketChannel sc2 = SocketChannel.open();
        try {
            sc1.configureBlocking(false);
            NioChannel channel = new NioChannel(sc1, new SocketBufferHandler(1024, 1024, false));
            NioEndpoint.NioSocketWrapper wrapper =
                    new NioEndpoint.NioSocketWrapper(channel, endpoint);
            channel.setSocketWrapper(wrapper);
            SelectionKey key = sc1.register(poller.getSelector(), SelectionKey.OP_READ, wrapper);

            Assert.assertFalse(wrapper.isClosed());

            // Connection is closed
            poller.cancelledKey(key);
            Assert.assertTrue(wrapper.isClosed());

            // Channel is recycled and re-used for a new connection
            channel.setIOChannel(sc2);
            Assert.assertTrue(channel.isOpen());

            // The wrapper for the old connection must still report closed
            Assert.assertTrue(wrapper.isClosed());
        } finally {
            sc1.close();
            sc2.close();
            poller.getSelector().close();
        }
    }


    @Test
    public void testNio2WrapperClosedAfterChannelReuse() throws Exception {
        Nio2Endpoint endpoint = new Nio2Endpoint();
        endpoint.setHandler(new TesterHandler<Nio2Channel>());

        AsynchronousSocketChannel asc1 = AsynchronousSocketChannel.open();
        AsynchronousSocketChannel asc2 = AsynchronousSocketChannel.open();
        try {
            Nio2Channel channel = new Nio2Channel(new SocketBufferHandler(1024, 1024, false));
            Nio2Endpoint.Nio2SocketWrapper wrapper =
                    new Nio2Endpoint.Nio2SocketWrapper(channel, endpoint);
            channel.reset(asc1, wrapper);

            Assert.assertFalse(wrapper.isClosed());

            // Connection is closed
            endpoint.closeSocket(wrapper);
            Assert.assertTrue(wrapper.isClosed());

            // Channel is recycled and re-used for a new connection
            Nio2Endpoint.Nio2SocketWrapper newWrapper =
                    new Nio2Endpoint.Nio2SocketWrapper(channel, endpoint);
            channel.reset(asc2, newWrapper);
            Assert.assertTrue(channel.isOpen());
            Assert.assertFalse(newWrapper.isClosed());

            // The wrapper for the old connection must still report closed
            Assert.assertTrue(wrapper.isClosed());
        } finally {
            asc1.close();
            asc2.close();
        }
    }


    private static class TesterHandler<S> implements Handler<S> {

        @Override
        public SocketState process(SocketWrapperBase<S> socket, SocketEvent status) {
            return SocketState.CLOSED;
        }

        @Override
        public Object getGlobal() {
            return null;
        }

        @Override
        public Set<S> getOpenSockets() {
            return Collections.emptySet();
        }

        @Override
        public void release(SocketWrapperBase<S> socketWrapper) {
            // NO-OP
        }

        @Override
        public void pause() {
            // NO-OP
        }

        @Override
        public void recycle() {
            // NO-OP
        }
    }
}
