package com.foodrescue.productservice.service;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Iterator;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Stockage sécurisé des images de produits envoyées par les marchands.
 * Protections : taille maximale, extension en liste blanche (jpg/png), vérification du CONTENU réel (signature binaire),
 * dimensions bornées (anti « bombe de décompression »), ré-encodage complet de l'image (supprime métadonnées et données
 * cachées, y compris un script glissé dans le fichier), nom de fichier généré par le serveur (jamais celui de l'utilisateur).
 */
@Service
public class ImageStorageService {

    private static final Pattern STORED_NAME = Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(png|jpg)$"); // NOSONAR
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final long MAX_PIXELS = 16_000_000L;

    @Value("${app.upload.dir:./uploads}")
    private String uploadDir;

    @Value("${app.upload.max-bytes:2097152}")
    private long maxBytes; // 2 Mo

    @Value("${app.upload.max-dimension:4096}")
    private int maxDimension;

    private Path root;

    // ⬇️ MODIFIÉ : Ajout de toString, equals et hashCode pour corriger l'alerte Sonar
    public record StoredImage(byte[] content, String contentType) {
        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            StoredImage that = (StoredImage) o;
            return Arrays.equals(content, that.content) && Objects.equals(contentType, that.contentType);
        }

        @Override
        public int hashCode() {
            return 31 * Arrays.hashCode(content) + Objects.hashCode(contentType);
        }

        @Override
        public String toString() {
            return "StoredImage[content=" + Arrays.toString(content) + ", contentType=" + contentType + "]";
        }
    }

    @PostConstruct
    void init() throws IOException {
        root = Paths.get(uploadDir).toAbsolutePath().normalize();
        Files.createDirectories(root);
    }

    public String store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw bad("Aucun fichier reçu.");
        }
        if (file.getSize() > maxBytes) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                    "Image trop volumineuse (" + (maxBytes / (1024 * 1024)) + " Mo maximum).");
        }

        String declaredExtension = extensionOf(file.getOriginalFilename());
        if (!"jpg".equals(declaredExtension) && !"jpeg".equals(declaredExtension) && !"png".equals(declaredExtension)) {
            throw bad("Format non autorisé : seuls les fichiers JPG, JPEG et PNG sont acceptés.");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw bad("Fichier illisible.");
        }
        if (bytes.length > maxBytes) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                    "Image trop volumineuse (" + (maxBytes / (1024 * 1024)) + " Mo maximum).");
        }

        // Le contenu réel doit correspondre à l'extension annoncée (on ne se fie pas au nom ni au Content-Type du client)
        String realType = detectType(bytes);
        String expectedType = "png".equals(declaredExtension) ? "png" : "jpg";
        if (realType == null || !realType.equals(expectedType)) {
            throw bad("Le contenu du fichier ne correspond pas à un véritable " + expectedType.toUpperCase(Locale.ROOT) + ".");
        }

        BufferedImage decoded = decodeWithLimits(bytes);
        byte[] cleaned = encode(decoded, realType);

        String filename = UUID.randomUUID() + "." + realType;
        try {
            Files.write(root.resolve(filename), cleaned, StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Impossible d'enregistrer l'image.");
        }
        return "/api/products/images/" + filename;
    }

    public StoredImage load(String filename) {
        // Nom strictement contrôlé : aucune traversée de répertoire possible (../, chemins absolus, etc.)
        if (filename == null || !STORED_NAME.matcher(filename).matches()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Image introuvable.");
        }
        Path path = root.resolve(filename).normalize();
        if (!path.startsWith(root) || !Files.isRegularFile(path)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Image introuvable.");
        }
        try {
            String type = filename.endsWith(".png") ? "image/png" : "image/jpeg";
            return new StoredImage(Files.readAllBytes(path), type);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Image introuvable.");
        }
    }

    // ---------- utilitaires ----------

    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private String extensionOf(String originalFilename) {
        if (originalFilename == null) {
            return "";
        }
        int dot = originalFilename.lastIndexOf('.');
        return dot < 0 ? "" : originalFilename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    // Signature binaire : PNG (8 octets) ou JPEG (FF D8 FF). Renvoie "png", "jpg" ou null
    private String detectType(byte[] b) {
        if (b.length >= 8) {
            boolean png = true;
            for (int i = 0; i < PNG_SIGNATURE.length; i++) {
                if (b[i] != PNG_SIGNATURE[i]) {
                    png = false;
                    break;
                }
            }
            if (png) {
                return "png";
            }
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        return null;
    }

    // Lit les dimensions SANS décoder l'image entière, puis décode seulement si elles sont raisonnables
    private BufferedImage decodeWithLimits(byte[] bytes) {
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw bad("Image illisible ou corrompue.");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width > maxDimension || height > maxDimension || (long) width * height > MAX_PIXELS) {
                    throw bad("Dimensions de l'image trop grandes (" + maxDimension + " x " + maxDimension + " pixels maximum).");
                }
                BufferedImage image = reader.read(0);
                if (image == null) {
                    throw bad("Image illisible ou corrompue.");
                }
                return image;
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            if (e instanceof ResponseStatusException status) {
                throw status;
            }
            throw bad("Image illisible ou corrompue.");
        }
    }

    // Ré-encodage : l'image est reconstruite pixel par pixel, tout le reste du fichier est abandonné
    private byte[] encode(BufferedImage image, String type) {
        try {
            BufferedImage toWrite = image;
            if ("jpg".equals(type)) {
                BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
                Graphics2D g = rgb.createGraphics();
                try {
                    g.setColor(Color.WHITE);
                    g.fillRect(0, 0, image.getWidth(), image.getHeight());
                    g.drawImage(image, 0, 0, null);
                } finally {
                    g.dispose();
                }
                toWrite = rgb;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (!ImageIO.write(toWrite, type, out)) {
                throw bad("Impossible de traiter cette image.");
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw bad("Impossible de traiter cette image.");
        }
    }
}