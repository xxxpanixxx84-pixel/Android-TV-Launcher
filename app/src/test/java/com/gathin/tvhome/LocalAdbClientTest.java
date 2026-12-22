package com.gathin.tvhome;

import org.junit.Test;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.Signature;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class LocalAdbClientTest {

    @Test
    public void fullFirstTimeAuthHandshakeAndShellCommand() throws Exception {
        AdbCrypto crypto = AdbCrypto.generateNew();
        byte[] token1 = "0123456789abcdefghij".getBytes(StandardCharsets.US_ASCII);
        byte[] token2 = "jihgfedcba9876543210".getBytes(StandardCharsets.US_ASCII);
        AtomicReference<Throwable> serverError = new AtomicReference<>();

        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByAddress(new byte[] { 127, 0, 0, 1 }))) {
            int port = server.getLocalPort();
            Thread t = new Thread(() -> {
                try (Socket client = server.accept()) {
                    InputStream in = client.getInputStream();
                    OutputStream out = client.getOutputStream();

                    // Expect CNXN
                    LocalAdbClient.AdbMessage cnxn = LocalAdbClient.readMessage(in);
                    assertEquals(LocalAdbClient.A_CNXN, cnxn.cmd);
                    assertEquals("host::\0", new String(cnxn.data, StandardCharsets.UTF_8));

                    // Send AUTH(TOKEN) #1
                    LocalAdbClient.writeMessage(out, LocalAdbClient.A_AUTH, LocalAdbClient.AUTH_TOKEN, 0, token1);

                    // Expect AUTH(SIGNATURE) and verify signature cryptographically
                    LocalAdbClient.AdbMessage sigMsg = LocalAdbClient.readMessage(in);
                    assertEquals(LocalAdbClient.A_AUTH, sigMsg.cmd);
                    assertEquals(LocalAdbClient.AUTH_SIGNATURE, sigMsg.arg0);
                    verifyAdbSig(crypto, token1, sigMsg.data);

                    // Pretend key is not authorized yet -> send AUTH(TOKEN) #2
                    LocalAdbClient.writeMessage(out, LocalAdbClient.A_AUTH, LocalAdbClient.AUTH_TOKEN, 0, token2);

                    // Expect AUTH(RSAPUBLICKEY)
                    LocalAdbClient.AdbMessage pubMsg = LocalAdbClient.readMessage(in);
                    assertEquals(LocalAdbClient.A_AUTH, pubMsg.cmd);
                    assertEquals(LocalAdbClient.AUTH_RSAPUBLICKEY, pubMsg.arg0);
                    assertArrayEquals(crypto.getAdbPublicKeyPayload(), pubMsg.data);

                    // User clicked OK -> send CNXN
                    LocalAdbClient.writeMessage(out, LocalAdbClient.A_CNXN, LocalAdbClient.A_VERSION, LocalAdbClient.MAX_DATA,
                            "device::ro.product.name=bravia\0".getBytes(StandardCharsets.UTF_8));

                    // Expect OPEN shell:...
                    LocalAdbClient.AdbMessage openMsg = LocalAdbClient.readMessage(in);
                    assertEquals(LocalAdbClient.A_OPEN, openMsg.cmd);
                    int clientStreamId = openMsg.arg0;
                    assertEquals("shell:pm disable-user --user 0 com.google.android.tvlauncher\0",
                            new String(openMsg.data, StandardCharsets.UTF_8));

                    int serverStreamId = 77;
                    LocalAdbClient.writeMessage(out, LocalAdbClient.A_OKAY, serverStreamId, clientStreamId, new byte[0]);

                    // Stream two WRTE chunks and expect OKAY after each
                    LocalAdbClient.writeMessage(out, LocalAdbClient.A_WRTE, serverStreamId, clientStreamId,
                            "Package com.google.android.tvlauncher ".getBytes(StandardCharsets.UTF_8));
                    LocalAdbClient.AdbMessage okay1 = LocalAdbClient.readMessage(in);
                    assertEquals(LocalAdbClient.A_OKAY, okay1.cmd);
                    assertEquals(clientStreamId, okay1.arg0);
                    assertEquals(serverStreamId, okay1.arg1);

                    LocalAdbClient.writeMessage(out, LocalAdbClient.A_WRTE, serverStreamId, clientStreamId,
                            "new state: disabled-user\n".getBytes(StandardCharsets.UTF_8));
                    LocalAdbClient.AdbMessage okay2 = LocalAdbClient.readMessage(in);
                    assertEquals(LocalAdbClient.A_OKAY, okay2.cmd);

                    // Close stream
                    LocalAdbClient.writeMessage(out, LocalAdbClient.A_CLSE, serverStreamId, clientStreamId, new byte[0]);
                    LocalAdbClient.AdbMessage clse = LocalAdbClient.readMessage(in);
                    assertEquals(LocalAdbClient.A_CLSE, clse.cmd);
                } catch (Throwable ex) {
                    serverError.set(ex);
                }
            });
            t.start();

            LocalAdbClient.Result result = LocalAdbClient.runShellCommandOnLoopbackPort(
                    crypto, port, "pm disable-user --user 0 com.google.android.tvlauncher",
                    2000, 3000, 3000, null);
            t.join(5000);

            assertNull("Server thread failed: " + serverError.get(), serverError.get());
            assertTrue(result.success);
            assertEquals(LocalAdbClient.ErrorType.NONE, result.errorType);
            assertEquals("Package com.google.android.tvlauncher new state: disabled-user\n", result.output);
        }
    }

    @Test
    public void connectionRefusedReturnsCleanError() throws Exception {
        AdbCrypto crypto = AdbCrypto.generateNew();
        int unusedPort;
        try (ServerSocket tmp = new ServerSocket(0, 1, InetAddress.getByAddress(new byte[] { 127, 0, 0, 1 }))) {
            unusedPort = tmp.getLocalPort();
        }
        LocalAdbClient.Result result = LocalAdbClient.runShellCommandOnLoopbackPort(
                crypto, unusedPort, "pm enable com.google.android.tvlauncher", 1000, 1000, 1000, null);
        assertFalse(result.success);
        assertEquals(LocalAdbClient.ErrorType.CONNECTION_REFUSED, result.errorType);
    }

    @Test
    public void authTimeoutReturnsAuthTimeoutError() throws Exception {
        AdbCrypto crypto = AdbCrypto.generateNew();
        byte[] token = new byte[20];
        Arrays.fill(token, (byte) 0x42);

        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByAddress(new byte[] { 127, 0, 0, 1 }))) {
            int port = server.getLocalPort();
            Thread t = new Thread(() -> {
                try (Socket client = server.accept()) {
                    InputStream in = client.getInputStream();
                    OutputStream out = client.getOutputStream();
                    LocalAdbClient.readMessage(in); // CNXN
                    LocalAdbClient.writeMessage(out, LocalAdbClient.A_AUTH, LocalAdbClient.AUTH_TOKEN, 0, token);
                    LocalAdbClient.readMessage(in); // AUTH_SIGNATURE
                    LocalAdbClient.writeMessage(out, LocalAdbClient.A_AUTH, LocalAdbClient.AUTH_TOKEN, 0, token);
                    LocalAdbClient.readMessage(in); // AUTH_RSAPUBLICKEY
                    // Simulate user never clicking OK on TV dialog
                    Thread.sleep(1500);
                } catch (Exception ignored) {
                }
            });
            t.start();

            LocalAdbClient.Result result = LocalAdbClient.runShellCommandOnLoopbackPort(
                    crypto, port, "pm enable com.google.android.tvlauncher", 1000, 1000, 250, null);
            t.join(3000);

            assertFalse(result.success);
            assertEquals(LocalAdbClient.ErrorType.AUTH_TIMEOUT, result.errorType);
        }
    }

    @Test
    public void payloadChecksumIsUnsignedByteSum() {
        byte[] data = new byte[] { (byte) 0xFF, 0x01, (byte) 0x80 };
        assertEquals(255 + 1 + 128, LocalAdbClient.payloadChecksum(data));
    }

    private static void verifyAdbSig(AdbCrypto crypto, byte[] token, byte[] sig) throws Exception {
        byte[] digestInfo = new byte[AdbCrypto.SHA1_DIGEST_INFO_PREFIX.length + token.length];
        System.arraycopy(AdbCrypto.SHA1_DIGEST_INFO_PREFIX, 0, digestInfo, 0, AdbCrypto.SHA1_DIGEST_INFO_PREFIX.length);
        System.arraycopy(token, 0, digestInfo, AdbCrypto.SHA1_DIGEST_INFO_PREFIX.length, token.length);
        Signature s = Signature.getInstance("NONEwithRSA");
        s.initVerify(crypto.getPublicKey());
        s.update(digestInfo);
        assertTrue(s.verify(sig));
    }
}
