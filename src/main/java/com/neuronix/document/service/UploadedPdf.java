package com.neuronix.document.service;

import com.neuronix.exception.BadRequestException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

/** An upload that was checked. The declared type and extension come from the client, so the content decides. */
record UploadedPdf(MultipartFile file, String name, String contentHash) {

    static final String CONTENT_TYPE = "application/pdf";
    private static final byte[] SIGNATURE = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final int MAX_NAME_LENGTH = 255;

    static UploadedPdf check(MultipartFile file) {
        if (file.isEmpty()) {
            throw new BadRequestException("File must not be empty");
        }
        try (InputStream content = new DigestInputStream(file.getInputStream(), MessageDigest.getInstance("SHA-256"))) {
            if (!Arrays.equals(content.readNBytes(SIGNATURE.length), SIGNATURE)) {
                throw new BadRequestException("Only PDF files are supported");
            }
            content.transferTo(OutputStream.nullOutputStream());
            byte[] hash = ((DigestInputStream) content).getMessageDigest().digest();
            return new UploadedPdf(file, cleanName(file.getOriginalFilename()), HexFormat.of().formatHex(hash));
        } catch (IOException exception) {
            throw new BadRequestException("The file could not be read");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    /** Drops any folder part and control characters. */
    static String cleanName(String original) {
        String name = original == null ? "" : original
                .substring(Math.max(original.lastIndexOf('/'), original.lastIndexOf('\\')) + 1)
                .replaceAll("\\p{Cntrl}", "")
                .trim();
        if (name.isEmpty()) {
            return "document.pdf";
        }
        return name.length() > MAX_NAME_LENGTH ? name.substring(name.length() - MAX_NAME_LENGTH) : name;
    }
}
