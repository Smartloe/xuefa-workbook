package com.chenxiray.xfsearch;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class DbRefreshTest {
    @Test public void parseThreeFields() {
        assertEquals(1765699200L, Db.parseBankVersion("1765699200\tabc\t9184"));
    }

    @Test public void parseLegacyFallsBackToZero() {
        assertEquals(0L, Db.parseBankVersion("abc\t9184"));
        assertEquals(0L, Db.parseBankVersion(""));
        assertEquals(0L, Db.parseBankVersion(null));
    }

    @Test public void firstRunCopies() {
        assertTrue(Db.needsAssetCopy(false, 0, 0, 100, ""));
    }

    @Test public void importedTinyBankIsPreserved() {
        assertFalse(Db.needsAssetCopy(true, 10, 0, 100, "imported"));
    }

    @Test public void sameVersionSkips() {
        assertFalse(Db.needsAssetCopy(true, 4_000_000, 100, 100, "asset"));
    }

    @Test public void newerAssetCopies() {
        assertTrue(Db.needsAssetCopy(true, 4_000_000, 99, 100, "asset"));
    }

    @Test public void olderAssetDoesNotOverrideRemote() {
        assertFalse(Db.needsAssetCopy(true, 4_000_000, 100, 50, "remote"));
    }

    @Test public void shortFileCopies() {
        assertTrue(Db.needsAssetCopy(true, 10, 100, 100, "asset"));
    }

    @Test public void requiredColumns() {
        Set<String> cols = new HashSet<>(Arrays.asList(
                "id", "bankId", "bankName", "type", "stem", "options", "answer",
                "recommended", "reviewStatus", "images", "repoAnswers", "sources",
                "reviewNotes", "stemNorm", "optionsNorm"));
        assertTrue(Db.hasRequiredColumns(cols));
        cols.remove("stemNorm");
        assertFalse(Db.hasRequiredColumns(cols));
    }

    @Test public void knownBuiltinSha() {
        assertTrue(Db.isKnownBuiltinSha(
                "aba93faddc83a66b5587de2dc29c71dc5356427811c7507bb515a7b9ab50d193"));
        assertFalse(Db.isKnownBuiltinSha("deadbeef"));
    }

    @Test public void remoteBlockedWhenImported() {
        assertFalse(Db.canInstallRemote("imported"));
        assertTrue(Db.canInstallRemote("asset"));
        assertTrue(Db.canInstallRemote("remote"));
    }

    @Test public void backupCopiesExistingBank() throws Exception {
        File dir = Files.createTempDirectory("xf-backup").toFile();
        File db = new File(dir, "search.db");
        Files.write(db.toPath(), new byte[]{1, 2, 3});
        Db.backupIfPresent(db);
        File bak = new File(dir, "search.db.bak");
        assertTrue(bak.exists());
        assertArrayEquals(new byte[]{1, 2, 3}, Files.readAllBytes(bak.toPath()));
        dir.delete();
    }

    @Test public void backupSkipsMissingFile() throws Exception {
        File dir = Files.createTempDirectory("xf-backup").toFile();
        Db.backupIfPresent(new File(dir, "search.db"));
        assertFalse(new File(dir, "search.db.bak").exists());
        dir.delete();
    }
}
