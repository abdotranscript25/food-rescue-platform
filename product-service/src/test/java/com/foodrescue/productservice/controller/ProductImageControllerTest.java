package com.foodrescue.productservice.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "app.upload.dir=${java.io.tmpdir}/food-rescue-product-images-test",
        "app.upload.max-bytes=2097152"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProductImageControllerTest {

    @Autowired
    private MockMvc mockMvc;

    private byte[] pngBytes() throws Exception {
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private MockMultipartFile upload(String name, byte[] content) {
        return new MockMultipartFile("file", name, "image/png", content);
    }

    private String extractUrl(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString();
        int start = body.indexOf("/api/products/images/");
        return body.substring(start, body.indexOf('"', start));
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/products/images : un marchand envoie une image valide (201 + URL)")
    void upload_shouldAcceptValidImage() throws Exception {
        mockMvc.perform(multipart("/api/products/images").file(upload("pain.png", pngBytes())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.url").value(org.hamcrest.Matchers.matchesPattern("^/api/products/images/[0-9a-f-]{36}\\.png$")));
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    @DisplayName("POST /api/products/images : un ADMIN peut aussi envoyer une image")
    void upload_adminShouldBeAllowed() throws Exception {
        mockMvc.perform(multipart("/api/products/images").file(upload("pain.png", pngBytes())))
                .andExpect(status().isCreated());
    }

    @Test
    @WithMockUser(username = "alice@test.com", roles = "CONSUMER")
    @DisplayName("POST /api/products/images : interdit à un client (403)")
    void upload_shouldBeForbiddenForConsumer() throws Exception {
        mockMvc.perform(multipart("/api/products/images").file(upload("pain.png", pngBytes())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/products/images : interdit sans authentification")
    void upload_shouldRequireAuthentication() throws Exception {
        mockMvc.perform(multipart("/api/products/images").file(upload("pain.png", pngBytes())))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/products/images : faux fichier image (script renommé en .png) → 400 avec message")
    void upload_shouldRejectFakeImage() throws Exception {
        mockMvc.perform(multipart("/api/products/images")
                        .file(upload("pirate.png", "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/products/images : extension interdite (svg) → 400")
    void upload_shouldRejectForbiddenExtension() throws Exception {
        mockMvc.perform(multipart("/api/products/images")
                        .file(upload("logo.svg", "<svg xmlns='http://www.w3.org/2000/svg'/>".getBytes(StandardCharsets.UTF_8))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/products/images : fichier trop volumineux → 413")
    void upload_shouldRejectTooLargeFile() throws Exception {
        byte[] tooBig = new byte[3 * 1024 * 1024];
        System.arraycopy(pngBytes(), 0, tooBig, 0, 8);

        mockMvc.perform(multipart("/api/products/images").file(upload("gros.png", tooBig)))
                .andExpect(status().isPayloadTooLarge());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("POST /api/products/images : sans fichier → 400")
    void upload_shouldRejectMissingFile() throws Exception {
        mockMvc.perform(multipart("/api/products/images"))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @WithMockUser(username = "martin@test.com", roles = "MERCHANT")
    @DisplayName("GET /api/products/images/{nom} : l'image envoyée est servie publiquement avec des en-têtes de sécurité")
    void get_shouldServeUploadedImagePublicly() throws Exception {
        MvcResult uploaded = mockMvc.perform(multipart("/api/products/images").file(upload("pain.png", pngBytes())))
                .andExpect(status().isCreated())
                .andReturn();
        String url = extractUrl(uploaded);

        // Lecture SANS utilisateur connecté (balise <img> sans cookie)
        MvcResult served = mockMvc.perform(get(url).with(anonymous()))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'"))
                .andExpect(header().string("Content-Disposition", "inline"))
                .andReturn();

        byte[] body = served.getResponse().getContentAsByteArray();
        assertTrue(body.length > 8);
        assertArrayEquals(new byte[]{(byte) 0x89, 'P', 'N', 'G'}, java.util.Arrays.copyOf(body, 4));
    }

    @Test
    @DisplayName("GET /api/products/images/{nom} : nom invalide ou inconnu → 404, sans authentification")
    void get_shouldReturn404ForUnknownOrInvalidNames() throws Exception {
        mockMvc.perform(get("/api/products/images/3f2b8c1e-1234-4abc-8def-0123456789ab.png"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/products/images/passwd"))
                .andExpect(status().isNotFound());
    }
}