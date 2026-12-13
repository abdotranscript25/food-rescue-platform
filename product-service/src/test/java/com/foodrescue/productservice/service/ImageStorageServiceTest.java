package com.foodrescue.productservice.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ImageStorageServiceTest {

    @TempDir
    Path tempDir;

    private ImageStorageService serviceWith(long maxBytes, int maxDimension) throws Exception {
        ImageStorageService service = new ImageStorageService();
        ReflectionTestUtils.setField(service, "uploadDir", tempDir.toString());
        ReflectionTestUtils.setField(service, "maxBytes", maxBytes);
        ReflectionTestUtils.setField(service, "maxDimension", maxDimension);
        service.init();
        return service;
    }

    private ImageStorageService service() throws Exception {
        return serviceWith(2L * 1024 * 1024, 4096);
    }

    private byte[] imageBytes(int width, int height, String format, int imageType) throws Exception {
        BufferedImage image = new BufferedImage(width, height, imageType);
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                image.setRGB(x, y, 0xFF3366CC);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, format, out));
        return out.toByteArray();
    }

    private byte[] png(int w, int h) throws Exception {
        return imageBytes(w, h, "png", BufferedImage.TYPE_INT_ARGB);
    }

    private byte[] jpeg(int w, int h) throws Exception {
        return imageBytes(w, h, "jpg", BufferedImage.TYPE_INT_RGB);
    }

    private MockMultipartFile file(String name, byte[] content) {
        return new MockMultipartFile("file", name, "image/png", content);
    }

    private int statusOf(ResponseStatusException ex) {
        return ex.getStatusCode().value();
    }

    private String filenameOf(String url) {
        return url.substring(url.lastIndexOf('/') + 1);
    }

    // ==========================================
    // Envois acceptés
    // ==========================================

    @Test
    @DisplayName("store : un PNG valide est enregistré sous un nom généré (UUID) et reste lisible")
    void store_shouldAcceptPng() throws Exception {
        ImageStorageService service = service();

        String url = service.store(file("ma photo.png", png(30, 20)));

        assertTrue(url.matches("^/api/products/images/[0-9a-f-]{36}\\.png$"));
        ImageStorageService.StoredImage stored = service.load(filenameOf(url));
        assertEquals("image/png", stored.contentType());
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(stored.content()));
        assertEquals(30, decoded.getWidth());
        assertEquals(20, decoded.getHeight());
    }

    @Test
    @DisplayName("store : un JPEG valide est accepté, avec l'extension .jpg ou .jpeg (toujours enregistré en .jpg)")
    void store_shouldAcceptJpeg() throws Exception {
        ImageStorageService service = service();

        String urlJpg = service.store(file("photo.JPG", jpeg(40, 40)));
        String urlJpeg = service.store(file("photo.jpeg", jpeg(40, 40)));

        assertTrue(urlJpg.endsWith(".jpg"));
        assertTrue(urlJpeg.endsWith(".jpg"));
        assertEquals("image/jpeg", service.load(filenameOf(urlJpg)).contentType());
        assertNotEquals(urlJpg, urlJpeg);
    }

    @Test
    @DisplayName("store : le nom fourni par l'utilisateur n'est jamais utilisé (traversée de répertoire impossible)")
    void store_shouldIgnoreUserFilename() throws Exception {
        ImageStorageService service = service();

        String url = service.store(file("../../etc/passwd.png", png(10, 10)));

        assertTrue(url.matches("^/api/products/images/[0-9a-f-]{36}\\.png$"));
        try (var files = Files.list(tempDir)) {
            assertEquals(1, files.count());
        }
    }

    @Test
    @DisplayName("store : les données ajoutées après l'image (script caché) sont supprimées par le ré-encodage")
    void store_shouldStripHiddenData() throws Exception {
        ImageStorageService service = service();
        byte[] original = png(10, 10);
        byte[] polyglot = new byte[original.length + 30];
        System.arraycopy(original, 0, polyglot, 0, original.length);
        byte[] payload = "<script>alert('xss')</script>".getBytes(StandardCharsets.UTF_8);
        System.arraycopy(payload, 0, polyglot, original.length, payload.length);

        String url = service.store(file("piege.png", polyglot));

        byte[] stored = service.load(filenameOf(url)).content();
        assertFalse(new String(stored, StandardCharsets.ISO_8859_1).contains("<script>"));
    }

    // ==========================================
    // Envois refusés
    // ==========================================

    @Test
    @DisplayName("store : fichier vide ou absent → 400")
    void store_shouldRejectEmptyFile() throws Exception {
        ImageStorageService service = service();

        assertEquals(400, statusOf(assertThrows(ResponseStatusException.class, () -> service.store(null))));
        assertEquals(400, statusOf(assertThrows(ResponseStatusException.class, () -> service.store(file("a.png", new byte[0])))));
    }

    @Test
    @DisplayName("store : image trop volumineuse → 413")
    void store_shouldRejectTooLargeFile() throws Exception {
        ImageStorageService small = serviceWith(100, 4096); // limite volontairement minuscule pour le test

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> small.store(file("a.png", png(200, 200))));

        assertEquals(413, statusOf(ex));
        assertTrue(ex.getReason().contains("volumineuse"));
    }

    @Test
    @DisplayName("store : extensions dangereuses ou non autorisées (gif, svg, php, exe, html, sans extension) → 400")
    void store_shouldRejectForbiddenExtensions() throws Exception {
        ImageStorageService service = service();
        byte[] content = png(10, 10);

        for (String name : new String[]{"a.gif", "a.svg", "a.php", "a.exe", "a.html", "a.webp", "a.png.php", "sans-extension", ""}) {
            ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> service.store(file(name, content)), name);
            assertEquals(400, statusOf(ex), name);
        }
    }

    @Test
    @DisplayName("store : le contenu doit correspondre à l'extension (un JPEG renommé en .png est refusé, et inversement)")
    void store_shouldRejectContentExtensionMismatch() throws Exception {
        ImageStorageService service = service();

        assertEquals(400, statusOf(assertThrows(ResponseStatusException.class, () -> service.store(file("a.png", jpeg(10, 10))))));
        assertEquals(400, statusOf(assertThrows(ResponseStatusException.class, () -> service.store(file("a.jpg", png(10, 10))))));
    }

    @Test
    @DisplayName("store : un faux fichier image (texte, SVG, script, PHP) renommé en .png → 400")
    void store_shouldRejectFakeImages() throws Exception {
        ImageStorageService service = service();
        String[] fakes = {
                "ceci est du texte",
                "<svg xmlns='http://www.w3.org/2000/svg'><script>alert(1)</script></svg>",
                "<?php system($_GET['c']); ?>",
                "<html><script>alert(1)</script></html>"
        };

        for (String fake : fakes) {
            ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                    () -> service.store(file("image.png", fake.getBytes(StandardCharsets.UTF_8))));
            assertEquals(400, statusOf(ex));
        }
    }

    @Test
    @DisplayName("store : une signature PNG suivie de données corrompues est refusée (image illisible)")
    void store_shouldRejectCorruptedImage() throws Exception {
        ImageStorageService service = service();
        byte[] valid = png(10, 10);
        byte[] truncated = java.util.Arrays.copyOf(valid, 20); // signature + début seulement

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> service.store(file("a.png", truncated)));

        assertEquals(400, statusOf(ex));
    }

    @Test
    @DisplayName("store : dimensions excessives (protection contre les « bombes de décompression ») → 400")
    void store_shouldRejectOversizedDimensions() throws Exception {
        ImageStorageService tiny = serviceWith(2L * 1024 * 1024, 10);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> tiny.store(file("a.png", png(20, 20))));

        assertEquals(400, statusOf(ex));
        assertTrue(ex.getReason().contains("Dimensions"));
    }

    // ==========================================
    // Lecture
    // ==========================================

    @Test
    @DisplayName("load : nom invalide (traversée, majuscules, extension inconnue, nul) → 404")
    void load_shouldRejectInvalidNames() throws Exception {
        ImageStorageService service = service();

        for (String name : new String[]{"../secret.png", "..%2Fsecret.png", "a.png", "3F2B8C1E-1234-4ABC-8DEF-0123456789AB.png",
                "3f2b8c1e-1234-4abc-8def-0123456789ab.svg", "3f2b8c1e-1234-4abc-8def-0123456789ab.png/../x", null}) {
            ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> service.load(name));
            assertEquals(404, statusOf(ex));
        }
    }

    @Test
    @DisplayName("load : nom valide mais fichier inexistant → 404")
    void load_shouldReturn404WhenMissing() throws Exception {
        ImageStorageService service = service();

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.load("3f2b8c1e-1234-4abc-8def-0123456789ab.png"));

        assertEquals(404, statusOf(ex));
    }
}