package com.gathin.tvhome;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Pure-Java ADB client strictly limited to the local loopback interface ({@code 127.0.0.1:5555}).
 *
 * <p>Never connects to any external host. Used solely by {@link StockLauncherActivity} so the user
 * can disable or re-enable the stock Android TV launcher directly on the TV without a PC.
 */
public final class LocalAdbClient {
    static final int A_CNXN = 0x4e584e43; // "CNXN"
    static final int A_AUTH = 0x48545541; // "AUTH"
    static final int A_OPEN = 0x4e45504f; // "OPEN"
    static final int A_OKAY = 0x59414b4f; // "OKAY"
    static final int A_CLSE = 0x45534c43; // "CLSE"
    static final int A_WRTE = 0x45545257; // "WRTE"

    static final int A_VERSION = 0x01000000;
    static final int MAX_DATA = 4096;
    static final int MAX_INCOMING_PAYLOAD = 1024 * 1024;
    static final int MAX_COLLECTED_OUTPUT = 64 * 1024;

    static final int AUTH_TOKEN = 1;
    static final int AUTH_SIGNATURE = 2;
    static final int AUTH_RSAPUBLICKEY = 3;

    static final int DEFAULT_PORT = 5555;
    static final int CONNECT_TIMEOUT_MS = 3_000;
    static final int IO_TIMEOUT_MS = 10_000;
    static final int AUTH_TIMEOUT_MS = 45_000;

    private static final int HEADER_BYTES = 24;
    private static final int LOCAL_STREAM_ID = 1;
    private static final byte[] EMPTY = new byte[0];
    private static final byte[] CNXN_PAYLOAD = "host::\0".getBytes(StandardCharsets.UTF_8);

    private LocalAdbClient() {}

    public enum ErrorType {
        NONE,
        CONNECTION_REFUSED,
        AUTH_TIMEOUT,
        PROTOCOL_ERROR,
        IO_ERROR
    }

    public static final class CancelHandle {
        private final AtomicReference<Socket> activeSocket = new AtomicReference<>();
        private volatile boolean cancelled;

        void attach(Socket socket) throws IOException {
            activeSocket.set(socket);
            if (cancelled) {
                closeQuietly(socket);
                throw new IOException("Cancelled");
            }
        }

        void detach(Socket socket) {
            activeSocket.compareAndSet(socket, null);
        }

        public void cancel() {
            cancelled = true;
            closeQuietly(activeSocket.getAndSet(null));
        }

        private static void closeQuietly(Socket socket) {
            if (socket != null) {
                try {
                    socket.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    public static final class Result {
        public final boolean success;
        public final String output;
        public final ErrorType errorType;
        public final String errorDetail;

        Result(boolean success, String output, ErrorType errorType, String errorDetail) {
            this.success = success;
            this.output = output;
            this.errorType = errorType;
            this.errorDetail = errorDetail;
        }

        static Result ok(String output) {
            return new Result(true, output, ErrorType.NONE, "");
        }

        static Result fail(ErrorType type, String detail) {
            return new Result(false, "", type, detail == null ? "" : detail);
        }
    }

    /**
     * Executes a single ADB {@code shell:} command against local {@code adbd} on {@code 127.0.0.1:5555}.
     */
    public static Result runShellCommand(AdbCrypto crypto, String command, CancelHandle cancelHandle) {
        return runShellCommandOnLoopbackPort(
                crypto, DEFAULT_PORT, command, CONNECT_TIMEOUT_MS, IO_TIMEOUT_MS, AUTH_TIMEOUT_MS, cancelHandle);
    }

    /**
     * Package-private overload for unit tests (always strictly bound to {@code 127.0.0.1}).
     */
    static Result runShellCommandOnLoopbackPort(
            AdbCrypto crypto,
            int port,
            String command,
            int connectTimeoutMs,
            int ioTimeoutMs,
            int authTimeoutMs,
            CancelHandle cancelHandle) {
        if (crypto == null) {
            return Result.fail(ErrorType.PROTOCOL_ERROR, "Missing ADB keypair");
        }
        if (command == null || command.isEmpty()) {
            return Result.fail(ErrorType.PROTOCOL_ERROR, "Empty shell command");
        }

        boolean waitingForAuthApproval = false;
        try (Socket socket = new Socket()) {
            if (cancelHandle != null) {
                cancelHandle.attach(socket);
            }
            try {
                InetAddress loopback = InetAddress.getByAddress(new byte[] { 127, 0, 0, 1 });
                socket.connect(new InetSocketAddress(loopback, port), connectTimeoutMs);
                socket.setTcpNoDelay(true);
                socket.setSoTimeout(ioTimeoutMs);

                InputStream in = socket.getInputStream();
                OutputStream out = socket.getOutputStream();

                // 1. Send CNXN handshake.
                writeMessage(out, A_CNXN, A_VERSION, MAX_DATA, CNXN_PAYLOAD);

                boolean sentSignature = false;
                boolean sentPublicKey = false;
                boolean connected = false;
                while (!connected) {
                    AdbMessage msg = readMessage(in);
                    if (msg.cmd == A_CNXN) {
                        waitingForAuthApproval = false;
                        connected = true;
                    } else if (msg.cmd == A_AUTH && msg.arg0 == AUTH_TOKEN) {
                        if (!sentSignature) {
                            byte[] sig = crypto.signToken(msg.data);
                            sentSignature = true;
                            writeMessage(out, A_AUTH, AUTH_SIGNATURE, 0, sig);
                        } else if (!sentPublicKey) {
                            sentPublicKey = true;
                            waitingForAuthApproval = true;
                            socket.setSoTimeout(authTimeoutMs);
                            writeMessage(out, A_AUTH, AUTH_RSAPUBLICKEY, 0, crypto.getAdbPublicKeyPayload());
                        } else {
                            return Result.fail(ErrorType.PROTOCOL_ERROR, "Repeated AUTH challenge");
                        }
                    } else {
                        return Result.fail(ErrorType.PROTOCOL_ERROR,
                                "Unexpected handshake cmd: 0x" + Integer.toHexString(msg.cmd));
                    }
                }

                // 2. Open shell stream.
                socket.setSoTimeout(ioTimeoutMs);
                byte[] openPayload = ("shell:" + command + "\0").getBytes(StandardCharsets.UTF_8);
                writeMessage(out, A_OPEN, LOCAL_STREAM_ID, 0, openPayload);

                boolean streamOpened = false;
                int remoteId = 0;
                ByteArrayOutputStream collected = new ByteArrayOutputStream();

                while (true) {
                    AdbMessage msg = readMessage(in);
                    if (msg.cmd == A_OKAY && msg.arg1 == LOCAL_STREAM_ID) {
                        remoteId = msg.arg0;
                        streamOpened = true;
                    } else if (msg.cmd == A_WRTE && msg.arg1 == LOCAL_STREAM_ID) {
                        remoteId = msg.arg0;
                        streamOpened = true;
                        if (msg.data.length > 0 && collected.size() < MAX_COLLECTED_OUTPUT) {
                            int allow = Math.min(msg.data.length, MAX_COLLECTED_OUTPUT - collected.size());
                            collected.write(msg.data, 0, allow);
                        }
                        writeMessage(out, A_OKAY, LOCAL_STREAM_ID, remoteId, EMPTY);
                    } else if (msg.cmd == A_CLSE && msg.arg1 == LOCAL_STREAM_ID) {
                        int peerId = msg.arg0 != 0 ? msg.arg0 : remoteId;
                        try {
                            writeMessage(out, A_CLSE, LOCAL_STREAM_ID, peerId, EMPTY);
                        } catch (IOException ignored) {
                            // Peer may have already closed the socket.
                        }
                        if (!streamOpened) {
                            return Result.fail(ErrorType.PROTOCOL_ERROR, "Shell stream rejected by adbd");
                        }
                        return Result.ok(new String(collected.toByteArray(), StandardCharsets.UTF_8));
                    } else if (msg.cmd == A_AUTH) {
                        return Result.fail(ErrorType.PROTOCOL_ERROR, "Unexpected AUTH after CNXN");
                    }
                }
            } finally {
                if (cancelHandle != null) {
                    cancelHandle.detach(socket);
                }
            }
        } catch (ConnectException e) {
            return Result.fail(ErrorType.CONNECTION_REFUSED, e.getMessage());
        } catch (SocketTimeoutException e) {
            return Result.fail(
                    waitingForAuthApproval ? ErrorType.AUTH_TIMEOUT : ErrorType.IO_ERROR,
                    e.getMessage());
        } catch (EOFException e) {
            return Result.fail(
                    waitingForAuthApproval ? ErrorType.AUTH_TIMEOUT : ErrorType.IO_ERROR,
                    waitingForAuthApproval ? "Authorization cancelled or closed by TV" : e.getMessage());
        } catch (GeneralSecurityException e) {
            return Result.fail(ErrorType.PROTOCOL_ERROR, e.getMessage());
        } catch (ProtocolException e) {
            return Result.fail(ErrorType.PROTOCOL_ERROR, e.getMessage());
        } catch (IOException e) {
            return Result.fail(ErrorType.IO_ERROR, e.getMessage());
        }
    }

    static int payloadChecksum(byte[] data) {
        int sum = 0;
        for (byte b : data) {
            sum += (b & 0xFF);
        }
        return sum;
    }

    static void writeMessage(OutputStream out, int cmd, int arg0, int arg1, byte[] data) throws IOException {
        byte[] payload = data == null ? EMPTY : data;
        ByteBuffer header = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(cmd);
        header.putInt(arg0);
        header.putInt(arg1);
        header.putInt(payload.length);
        header.putInt(payloadChecksum(payload));
        header.putInt(cmd ^ 0xFFFFFFFF);
        out.write(header.array());
        if (payload.length > 0) {
            out.write(payload);
        }
        out.flush();
    }

    static AdbMessage readMessage(InputStream in) throws IOException, ProtocolException {
        byte[] headerBytes = readExact(in, HEADER_BYTES);
        ByteBuffer header = ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN);
        int cmd = header.getInt();
        int arg0 = header.getInt();
        int arg1 = header.getInt();
        int dataLength = header.getInt();
        header.getInt(); // data_crc32 (optional on protocol >= 0x01000001)
        int magic = header.getInt();

        if (magic != (cmd ^ 0xFFFFFFFF)) {
            throw new ProtocolException("Invalid ADB magic for cmd 0x" + Integer.toHexString(cmd));
        }
        if (dataLength < 0 || dataLength > MAX_INCOMING_PAYLOAD) {
            throw new ProtocolException("Invalid ADB payload length: " + dataLength);
        }
        byte[] payload = dataLength == 0 ? EMPTY : readExact(in, dataLength);
        return new AdbMessage(cmd, arg0, arg1, payload);
    }

    private static byte[] readExact(InputStream in, int length) throws IOException {
        byte[] buf = new byte[length];
        int offset = 0;
        while (offset < length) {
            int read = in.read(buf, offset, length - offset);
            if (read < 0) {
                throw new EOFException("Unexpected end of ADB stream");
            }
            offset += read;
        }
        return buf;
    }

    static final class AdbMessage {
        final int cmd;
        final int arg0;
        final int arg1;
        final byte[] data;

        AdbMessage(int cmd, int arg0, int arg1, byte[] data) {
            this.cmd = cmd;
            this.arg0 = arg0;
            this.arg1 = arg1;
            this.data = data;
        }
    }

    private static final class ProtocolException extends Exception {
        ProtocolException(String message) {
            super(message);
        }
    }
}
