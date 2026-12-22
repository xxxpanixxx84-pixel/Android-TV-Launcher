package com.gathin.tvhome;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAKeyGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

import javax.crypto.Cipher;

/**
 * Pure-Java RSA-2048 key management and ADB AUTH signing/encoding for Android {@code adbd}.
 *
 * <p>Generates and persists a PKCS#8 private key and X.509 public key in the app's private storage
 * directory so Android TV remembers "Always allow USB debugging" across sessions.
 */
public final class AdbCrypto {
    static final int KEY_BITS = 2048;
    static final int KEY_LENGTH_WORDS = KEY_BITS / 32; // 64
    static final int ADB_PUBLIC_KEY_STRUCT_BYTES = 4 + 4 + (KEY_LENGTH_WORDS * 4) + (KEY_LENGTH_WORDS * 4) + 4; // 524
    static final String KEY_IDENTITY = " ninja-tv-home@localhost\0";

    private static final String PRIVATE_KEY_FILE = "adb_key.priv";
    private static final String PUBLIC_KEY_FILE = "adb_key.pub";

    // ASN.1 DER DigestInfo prefix for SHA-1 (15 bytes) expected by BoringSSL RSA_verify(NID_sha1, ...).
    static final byte[] SHA1_DIGEST_INFO_PREFIX = new byte[] {
        0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e,
        0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14
    };

    private final KeyPair keyPair;
    private byte[] cachedPublicKeyPayload;

    private AdbCrypto(KeyPair keyPair) {
        this.keyPair = keyPair;
    }

    /**
     * Loads an existing RSA-2048 keypair from {@code dir} or generates and saves a new one.
     */
    public static AdbCrypto loadOrCreate(File dir) throws IOException, GeneralSecurityException {
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Could not create key directory: " + dir);
        }
        File privFile = new File(dir, PRIVATE_KEY_FILE);
        File pubFile = new File(dir, PUBLIC_KEY_FILE);

        if (privFile.isFile() && pubFile.isFile()) {
            try {
                KeyFactory kf = KeyFactory.getInstance("RSA");
                PrivateKey priv = kf.generatePrivate(new PKCS8EncodedKeySpec(readAllBytes(privFile)));
                PublicKey pub = kf.generatePublic(new X509EncodedKeySpec(readAllBytes(pubFile)));
                if (pub instanceof RSAPublicKey
                        && ((RSAPublicKey) pub).getModulus().bitLength() == KEY_BITS) {
                    return new AdbCrypto(new KeyPair(pub, priv));
                }
            } catch (GeneralSecurityException | IOException ignored) {
                // Corrupted or incompatible key files: regenerate cleanly below.
            }
        }

        AdbCrypto fresh = generateNew();
        writePrivateKey(privFile, fresh.keyPair.getPrivate().getEncoded());
        writeBytes(pubFile, fresh.keyPair.getPublic().getEncoded());
        return fresh;
    }

    /**
     * Generates a fresh in-memory RSA-2048 keypair (F4 = 65537 public exponent).
     */
    public static AdbCrypto generateNew() throws GeneralSecurityException {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(new RSAKeyGenParameterSpec(KEY_BITS, RSAKeyGenParameterSpec.F4));
        return new AdbCrypto(kpg.generateKeyPair());
    }

    public RSAPublicKey getPublicKey() {
        return (RSAPublicKey) keyPair.getPublic();
    }

    /**
     * Signs a 20-byte {@code AUTH_TOKEN} using RSASSA-PKCS1-v1_5 with the SHA-1 DigestInfo prefix
     * as required by Android {@code adbd}.
     */
    public byte[] signToken(byte[] token) throws GeneralSecurityException {
        if (token == null || token.length != 20) {
            throw new IllegalArgumentException("ADB AUTH token must be exactly 20 bytes");
        }
        byte[] digestInfo = new byte[SHA1_DIGEST_INFO_PREFIX.length + token.length];
        System.arraycopy(SHA1_DIGEST_INFO_PREFIX, 0, digestInfo, 0, SHA1_DIGEST_INFO_PREFIX.length);
        System.arraycopy(token, 0, digestInfo, SHA1_DIGEST_INFO_PREFIX.length, token.length);

        Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        cipher.init(Cipher.ENCRYPT_MODE, keyPair.getPrivate());
        return cipher.doFinal(digestInfo);
    }

    /**
     * Encodes the 524-byte Android {@code RSAPublicKey} binary struct (little-endian).
     */
    public byte[] encodeAdbPublicKeyStruct() {
        RSAPublicKey pub = getPublicKey();
        BigInteger n = pub.getModulus();
        BigInteger e = pub.getPublicExponent();

        BigInteger r32 = BigInteger.ONE.shiftLeft(32);
        BigInteger r = BigInteger.ONE.shiftLeft(KEY_BITS);
        BigInteger rr = r.modPow(BigInteger.valueOf(2), n);
        int n0inv = r32.subtract(n.modInverse(r32)).intValue();

        ByteBuffer buf = ByteBuffer.allocate(ADB_PUBLIC_KEY_STRUCT_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(KEY_LENGTH_WORDS);
        buf.putInt(n0inv);
        putLittleEndianWords(buf, n, KEY_LENGTH_WORDS);
        putLittleEndianWords(buf, rr, KEY_LENGTH_WORDS);
        buf.putInt(e.intValue());
        return buf.array();
    }

    /**
     * Returns the wire payload for {@code AUTH_RSAPUBLICKEY}: Base64(struct) + identity + NUL.
     */
    public byte[] getAdbPublicKeyPayload() {
        if (cachedPublicKeyPayload == null) {
            String base64 = Base64.getEncoder().encodeToString(encodeAdbPublicKeyStruct());
            cachedPublicKeyPayload = (base64 + KEY_IDENTITY).getBytes(StandardCharsets.UTF_8);
        }
        return cachedPublicKeyPayload.clone();
    }

    private static void putLittleEndianWords(ByteBuffer buf, BigInteger value, int wordCount) {
        BigInteger mask = BigInteger.valueOf(0xFFFFFFFFL);
        BigInteger cur = value;
        for (int i = 0; i < wordCount; i++) {
            buf.putInt(cur.and(mask).intValue());
            cur = cur.shiftRight(32);
        }
    }

    private static byte[] readAllBytes(File file) throws IOException {
        long len = file.length();
        if (len <= 0 || len > 16 * 1024) {
            throw new IOException("Unexpected key file size: " + len);
        }
        byte[] data = new byte[(int) len];
        try (FileInputStream in = new FileInputStream(file)) {
            int offset = 0;
            while (offset < data.length) {
                int read = in.read(data, offset, data.length - offset);
                if (read < 0) {
                    throw new IOException("Unexpected EOF reading " + file.getName());
                }
                offset += read;
            }
        }
        return data;
    }

    private static void writePrivateKey(File file, byte[] data) throws IOException {
        if (!file.exists()) {
            file.createNewFile();
        }
        // Restrict permissions to owner read/write (0600) before writing key material.
        file.setReadable(false, false);
        file.setWritable(false, false);
        file.setExecutable(false, false);
        file.setReadable(true, true);
        file.setWritable(true, true);
        writeBytes(file, data);
    }

    private static void writeBytes(File file, byte[] data) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(data);
            out.getFD().sync();
        }
    }
}
