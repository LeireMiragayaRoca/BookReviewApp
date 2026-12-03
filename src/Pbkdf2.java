import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class Pbkdf2 {
    private static final int ITERATIONS = 600_000;
    private static final int KEY_BITS = 256;
    private static final int SALT_BYTES = 16;
    private static final SecureRandom RANDOM = new SecureRandom();

    private static byte[] derive(
        char[] password, byte[] salt, int iterations
    ) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(
            password, salt, iterations, KEY_BITS
        );

        try {
            SecretKeyFactory factory =
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return factory.generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    public static String hash(char[] password)
        throws GeneralSecurityException {
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);

        byte[] derivedKey = derive(password, salt, ITERATIONS);
        Base64.Encoder encoder = Base64.getEncoder().withoutPadding();

        return ITERATIONS + ":"
            + encoder.encodeToString(salt) + ":"
            + encoder.encodeToString(derivedKey);
    }

    public static boolean verify(char[] password, String stored)
        throws GeneralSecurityException {
        try {
            String[] parts = stored.split(":", -1);
            if (parts.length != 3) {
                return false;
            }

            int iterations = Integer.parseInt(parts[0]);
            if (iterations <= 0) {
                return false;
            }

            Base64.Decoder decoder = Base64.getDecoder();
            byte[] salt = decoder.decode(parts[1]);
            byte[] expected = decoder.decode(parts[2]);
            byte[] actual = derive(password, salt, iterations);

            return MessageDigest.isEqual(expected, actual);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}