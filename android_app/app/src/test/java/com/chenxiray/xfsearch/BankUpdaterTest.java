package com.chenxiray.xfsearch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.GZIPOutputStream;

public class BankUpdaterTest {
    private static final String JSON =
            "{\"bankVersion\":101,\"count\":9184,\"dbUrl\":\"https://e/db\","
            + "\"mirrorUrl\":\"https://m/db\",\"sha256\":\"abc\",\"notes\":\"n\"}";

    @Test public void parseValidJson() throws Exception {
        BankUpdater.BankInfo info = BankUpdater.parseBankJson(JSON);
        assertEquals(101L, info.version);
        assertEquals(9184, info.count);
        assertEquals("https://e/db", info.dbUrl);
        assertEquals("https://m/db", info.mirrorUrl);
        assertEquals("abc", info.sha256);
    }

    @Test public void parseRejectsMissingUrlOrSha() {
        assertThrows("{\"bankVersion\":101,\"sha256\":\"abc\"}");
        assertThrows("{\"bankVersion\":101,\"dbUrl\":\"https://e/db\"}");
    }

    private static void assertThrows(String json) {
        try {
            BankUpdater.parseBankJson(json);
            throw new AssertionError("expected exception");
        } catch (Exception expected) {
        }
    }

    @Test public void newerRules() throws Exception {
        BankUpdater.BankInfo info = BankUpdater.parseBankJson(JSON);
        assertTrue(BankUpdater.isNewer(info, 100, 100, "asset"));
        assertTrue(BankUpdater.isNewer(info, 100, 50, "remote"));
        assertFalse(BankUpdater.isNewer(info, 101, 100, "asset"));
        assertFalse(BankUpdater.isNewer(info, 99, 200, "remote"));
        assertFalse(BankUpdater.isNewer(info, 0, 0, "imported"));
    }

    @Test public void downloadRejectsOversize() throws Exception {
        try (TestServer server = new TestServer(200, new byte[2048])) {
            File dir = Files.createTempDirectory("xf-dl").toFile();
            File dst = new File(dir, "search.db.gz");
            boolean failed = false;
            try {
                BankUpdater.download(server.url("/big"), dst, 1024);
            } catch (IOException expected) {
                failed = true;
            }
            assertTrue(failed);
            assertFalse(dst.exists());
            dir.delete();
        }
    }

    @Test public void httpsOnly() {
        assertTrue(BankUpdater.isHttpsUrl("https://a/b"));
        assertFalse(BankUpdater.isHttpsUrl("http://a/b"));
        assertFalse(BankUpdater.isHttpsUrl(null));
    }

    @Test public void prepareRejectsOversizedDecompression() throws Exception {
        File dir = Files.createTempDirectory("xf-prep").toFile();
        File gz = gzip(dir, new byte[4096]);
        boolean failed = false;
        try {
            BankUpdater.prepareDatabase(gz, BankUpdater.sha256(gz), 1,
                    (f, count) -> true, 1024);
        } catch (IOException expected) {
            failed = true;
        }
        assertTrue(failed);
        dir.delete();
    }

    @Test public void prepareRejectsBadSha() throws Exception {
        File dir = Files.createTempDirectory("xf-prep").toFile();
        File gz = gzip(dir, new byte[]{1, 2, 3});
        boolean failed = false;
        try {
            BankUpdater.prepareDatabase(gz, "deadbeef", 1, (db, count) -> true);
        } catch (IOException expected) {
            failed = true;
        }
        assertTrue(failed);
        dir.delete();
    }

    @Test public void prepareRejectsVerifierFalse() throws Exception {
        File dir = Files.createTempDirectory("xf-prep").toFile();
        File gz = gzip(dir, new byte[]{1, 2, 3});
        boolean failed = false;
        try {
            BankUpdater.prepareDatabase(gz, BankUpdater.sha256(gz), 1, (db, count) -> false);
        } catch (IOException expected) {
            failed = true;
        }
        assertTrue(failed);
        dir.delete();
    }

    @Test public void prepareAcceptsValid() throws Exception {
        File dir = Files.createTempDirectory("xf-prep").toFile();
        File gz = gzip(dir, new byte[]{1, 2, 3});
        File db = BankUpdater.prepareDatabase(gz, BankUpdater.sha256(gz), 1,
                (f, count) -> count == 1);
        assertNotNull(db);
        assertTrue(db.exists());
        dir.delete();
    }

    @Test public void fetchFallsBackToSecondUrl() throws Exception {
        try (TestServer bad = new TestServer(500, new byte[0]);
             TestServer good = new TestServer(200, JSON.getBytes(StandardCharsets.UTF_8))) {
            BankUpdater.BankInfo info = BankUpdater.fetchBankInfo(
                    bad.url("/bad"), good.url("/good"));
            assertNotNull(info);
            assertEquals(101L, info.version);
        }
    }

    private static File gzip(File dir, byte[] content) throws IOException {
        File gz = new File(dir, "search.db.gz");
        try (GZIPOutputStream out = new GZIPOutputStream(new FileOutputStream(gz))) {
            out.write(content);
        }
        return gz;
    }

    private static final class TestServer implements AutoCloseable {
        private final ServerSocket socket;
        private final Thread thread;

        TestServer(int code, byte[] body) throws IOException {
            socket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
            thread = new Thread(() -> {
                while (!socket.isClosed()) {
                    try (Socket s = socket.accept();
                         BufferedReader in = new BufferedReader(new InputStreamReader(
                                 s.getInputStream(), StandardCharsets.ISO_8859_1));
                         OutputStream out = s.getOutputStream()) {
                        String line = in.readLine();
                        if (line == null) continue;
                        while (true) {
                            String h = in.readLine();
                            if (h == null || h.isEmpty()) break;
                        }
                        String head = "HTTP/1.1 " + code + " X\r\nContent-Length: "
                                + body.length + "\r\nConnection: close\r\n\r\n";
                        out.write(head.getBytes(StandardCharsets.ISO_8859_1));
                        out.write(body);
                        out.flush();
                    } catch (Exception ignored) {
                    }
                }
            });
            thread.setDaemon(true);
            thread.start();
        }

        String url(String path) {
            return "http://127.0.0.1:" + socket.getLocalPort() + path;
        }

        @Override public void close() throws IOException {
            socket.close();
        }
    }
}
