package ru.mephi.finance.infra;

import ru.mephi.finance.core.FinanceService;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

public final class PasswordHasher implements FinanceService.Passwords {
    private static final int ITERATIONS = 600_000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;
    private final SecureRandom random = new SecureRandom();

    @Override
    public String hash(char[] password) {
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        var base64 = Base64.getEncoder();
        return base64.encodeToString(salt) + ":" + base64.encodeToString(derive(password, salt));
    }

    @Override
    public boolean matches(char[] password, String hash) {
        String[] parts = hash.split(":", -1);
        if (parts.length != 2) {
            return false;
        }
        try {
            var base64 = Base64.getDecoder();
            byte[] salt = base64.decode(parts[0]);
            byte[] key = base64.decode(parts[1]);
            return salt.length == SALT_BYTES && key.length == KEY_BITS / Byte.SIZE
                    && MessageDigest.isEqual(key, derive(password, salt));
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private byte[] derive(char[] password, byte[] salt) {
        var specification = new PBEKeySpec(password, salt, ITERATIONS, KEY_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(specification).getEncoded();
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Не удалось обработать пароль.", exception);
        } finally {
            specification.clearPassword();
        }
    }
}
