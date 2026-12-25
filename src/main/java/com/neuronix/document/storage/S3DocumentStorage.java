package com.neuronix.document.storage;

import com.neuronix.config.StorageProperties;
import com.neuronix.exception.StorageUnavailableException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

import java.io.IOException;
import java.io.InputStream;

@Component
@RequiredArgsConstructor
public class S3DocumentStorage implements DocumentStorage {

    private final S3Client s3Client;
    private final StorageProperties properties;

    @Override
    public void store(String key, MultipartFile file, String contentType) {
        try (InputStream content = file.getInputStream()) {
            s3Client.putObject(
                    request -> request.bucket(properties.bucket()).key(key).contentType(contentType),
                    RequestBody.fromInputStream(content, file.getSize()));
        } catch (IOException | SdkException exception) {
            throw new StorageUnavailableException(exception);
        }
    }

    @Override
    public byte[] load(String key) {
        try {
            return s3Client.getObjectAsBytes(request -> request.bucket(properties.bucket()).key(key)).asByteArray();
        } catch (SdkException exception) {
            throw new StorageUnavailableException(exception);
        }
    }

    @Override
    public void delete(String key) {
        try {
            s3Client.deleteObject(request -> request.bucket(properties.bucket()).key(key));
        } catch (SdkException exception) {
            throw new StorageUnavailableException(exception);
        }
    }
}
