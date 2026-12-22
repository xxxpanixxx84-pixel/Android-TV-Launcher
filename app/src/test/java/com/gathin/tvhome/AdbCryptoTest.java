package com.gathin.tvhome;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

import javax.crypto.Cipher;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class AdbCryptoTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void publicKeyStructMatchesAndroidAdbdSpec() throws Exception {
        AdbCrypto crypto = AdbCrypto.generateNew();
        RSAPublicKey pub = crypto.getPublicKey();
        byte[] struct = crypto.encodeAdbPublicKeyStruct();

        assertEquals(524, struct.length);

        ByteBuffer buf = ByteBuffer.wrap(struct).order(ByteOrder.LITTLE_ENDIAN);
        int len = buf.getInt();
        int n0inv = buf.getInt();
        assertEquals(64, len);

        BigInteger nDecoded = readLittleEndianWords(buf, 64);
        BigInteger rrDecoded = readLittleEndianWords(buf, 64);
        int exponent = buf.getInt();

        assertEquals(pub.getModulus(), nDecoded);
        assertEquals(65537, exponent);

        // Verify n0inv * n[0] == -1 (mod 2^32) -> 0xFFFFFFFF unsigned.
        long n0 = pub.getModulus().and(BigInteger.valueOf(0xFFFFFFFFL)).longValue();
        long product = ((n0inv & 0xFFFFFFFFL) * n0) & 0xFFFFFFFFL;
        assertEquals(0xFFFFFFFFL, product);

        // Verify rr == R^2 mod n where R = 2^2048.
        BigInteger expectedRr = BigInteger.ONE.shiftLeft(2048 * 2).mod(pub.getModulus());
        assertEquals(expectedRr, rrDecoded);
    }

    @Test
    public void publicKeyWirePayloadHasBase64IdentityAndNul() throws Exception {
        AdbCrypto crypto = AdbCrypto.generateNew();
        byte[] payload = crypto.getAdbPublicKeyPayload();

        assertTrue(payload.length > 0);
        assertEquals(0, payload[payload.length - 1]);

        String text = new String(payload, 0, payload.length - 1, StandardCharsets.UTF_8);
        assertTrue(text.endsWith(" ninja-tv-home@localhost"));

        String base64Part = text.substring(0, text.indexOf(' '));
        byte[] decoded = Base64.getDecoder().decode(base64Part);
        assertEquals(524, decoded.length);
        assertArrayEquals(crypto.encodeAdbPublicKeyStruct(), decoded);
    }

    @Test
    public void signTokenProducesValidPkcs1v15Sha1Signature() throws Exception {
        AdbCrypto crypto = AdbCrypto.generateNew();
        byte[] token = new byte[20];
        new SecureRandom().nextBytes(token);

        byte[] sig = crypto.signToken(token);
        assertEquals(256, sig.length);

        byte[] expectedDigestInfo = new byte[AdbCrypto.SHA1_DIGEST_INFO_PREFIX.length + token.length];
        System.arraycopy(AdbCrypto.SHA1_DIGEST_INFO_PREFIX, 0, expectedDigestInfo, 0, AdbCrypto.SHA1_DIGEST_INFO_PREFIX.length);
        System.arraycopy(token, 0, expectedDigestInfo, AdbCrypto.SHA1_DIGEST_INFO_PREFIX.length, token.length);

        // 1. Verify via RSA/ECB/PKCS1Padding DECRYPT_MODE with public key.
        Cipher verifierCipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        verifierCipher.init(Cipher.DECRYPT_MODE, crypto.getPublicKey());
        byte[] recovered = verifierCipher.doFinal(sig);
        assertArrayEquals(expectedDigestInfo, recovered);

        // 2. Verify via standard JCA NONEwithRSA Signature with public key.
        Signature noneWithRsa = Signature.getInstance("NONEwithRSA");
        noneWithRsa.initVerify(crypto.getPublicKey());
        noneWithRsa.update(expectedDigestInfo);
        assertTrue(noneWithRsa.verify(sig));
    }

    @Test
    public void loadOrCreatePersistsKeypairAcrossCalls() throws Exception {
        File dir = tmp.newFolder("keys");
        AdbCrypto first = AdbCrypto.loadOrCreate(dir);
        AdbCrypto second = AdbCrypto.loadOrCreate(dir);

        assertEquals(first.getPublicKey().getModulus(), second.getPublicKey().getModulus());
        assertArrayEquals(first.getAdbPublicKeyPayload(), second.getAdbPublicKeyPayload());
        assertTrue(new File(dir, "adb_key.priv").isFile());
        assertTrue(new File(dir, "adb_key.pub").isFile());
    }

    @Test
    public void signTokenRejectsWrongLength() throws Exception {
        AdbCrypto crypto = AdbCrypto.generateNew();
        try {
            crypto.signToken(new byte[16]);
            fail("Expected IllegalArgumentException for 16-byte token");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }

    private static BigInteger readLittleEndianWords(ByteBuffer buf, int wordCount) {
        BigInteger value = BigInteger.ZERO;
        for (int i = 0; i < wordCount; i++) {
            long word = buf.getInt() & 0xFFFFFFFFL;
            value = value.or(BigInteger.valueOf(word).shiftLeft(i * 32));
        }
        return value;
    }
}
