package com.auditflow.api.adapter.out.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalFileStorageTest {

    @TempDir
    Path root;

    @Test
    void storesUnderTenantAndDeletes() throws Exception {
        var storage = new LocalFileStorage(new StorageProperties(root));

        String path = storage.store("t-1", "doc-1", new byte[] {1, 2, 3});

        assertThat(Path.of(path)).isEqualTo(root.resolve("t-1").resolve("doc-1"));
        assertThat(Files.readAllBytes(Path.of(path))).containsExactly(1, 2, 3);

        storage.delete(path);
        assertThat(Path.of(path)).doesNotExist();
    }

    @Test
    void rejectsPathTraversal() {
        var storage = new LocalFileStorage(new StorageProperties(root));

        assertThatThrownBy(() -> storage.store("../etc", "passwd", new byte[] {1}))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
