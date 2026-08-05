package com.agent.file;

import com.agent.exception.FileOperationException;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Base64;

public class FileDecryptService {

    private static final String ALGORITHM = "AES";
    private static final String TRANSFORMATION =
            "AES/GCM/NoPadding";

    private static final int TAG_SIZE_BITS = 128;

    public void decrypt(
            InputStream encryptedInputStream,
            OutputStream decryptedOutputStream,
            String base64Key,
            String base64Iv) {

        if (encryptedInputStream == null) {
            throw new IllegalArgumentException(
                    "Зашифрованный поток не должен быть null"
            );
        }

        if (decryptedOutputStream == null) {
            throw new IllegalArgumentException(
                    "Выходной поток не должен быть null"
            );
        }

        if (base64Key == null || base64Key.isBlank()) {
            throw new FileOperationException(
                    "Не указан ключ расшифровки файла"
            );
        }

        if (base64Iv == null || base64Iv.isBlank()) {
            throw new FileOperationException(
                    "Не указан вектор инициализации файла"
            );
        }

        try {
            byte[] keyBytes =
                    Base64.getDecoder()
                            .decode(base64Key);

            byte[] ivBytes =
                    Base64.getDecoder()
                            .decode(base64Iv);

            SecretKeySpec secretKey =
                    new SecretKeySpec(
                            keyBytes,
                            ALGORITHM
                    );

            GCMParameterSpec gcmSpec =
                    new GCMParameterSpec(
                            TAG_SIZE_BITS,
                            ivBytes
                    );

            Cipher cipher =
                    Cipher.getInstance(
                            TRANSFORMATION
                    );

            cipher.init(
                    Cipher.DECRYPT_MODE,
                    secretKey,
                    gcmSpec
            );

            try (CipherInputStream cipherInputStream =
                         new CipherInputStream(
                                 encryptedInputStream,
                                 cipher
                         )) {

                cipherInputStream.transferTo(
                        decryptedOutputStream
                );
            }

        } catch (IllegalArgumentException e) {
            throw new FileOperationException(
                    "Ключ или вектор инициализации имеют некорректный Base64-формат",
                    e
            );

        } catch (Exception e) {
            throw new FileOperationException(
                    "Не удалось расшифровать файл",
                    e
            );
        }
    }
}