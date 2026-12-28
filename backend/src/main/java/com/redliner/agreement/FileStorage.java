package com.redliner.agreement;

import java.io.IOException;
import java.io.InputStream;

public interface FileStorage {
    String store(String extension, InputStream data) throws IOException;
    InputStream open(String storageKey) throws IOException;
    void delete(String storageKey);
}
