package com.neuronix.document.storage;

import org.springframework.web.multipart.MultipartFile;

/** Keeps the original files. Every method throws StorageUnavailableException when the storage cannot be reached. */
public interface DocumentStorage {

    void store(String key, MultipartFile file, String contentType);

    byte[] load(String key);

    /** Does nothing if the file is already gone. */
    void delete(String key);
}
