package kg.weygo.service;

import java.io.IOException;
import java.nio.file.*;
import java.util.Locale;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@Service
public class PhotoStorage {
    private final Path root;

    public PhotoStorage(@Value("${weygo.uploads}") String directory) {
        root = Path.of(directory).toAbsolutePath().normalize();
    }

    public byte[] readPhoto(String name) throws IOException {
        if (name == null || !name.matches("[a-fA-F0-9-]{36}[.](jpeg|png)")) throw new NoSuchFileException("photo");
        Path path = root.resolve(name);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new NoSuchFileException("photo");
        return Files.readAllBytes(path);
    }

    public String save(MultipartFile file, String label) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Добавьте " + label);
        }
        String error = "Проверьте " + label + ". Нужен файл JPG или PNG до 5 МБ и 20 Мп.";
        if (file.getSize() > 5 * 1024 * 1024) {
            throw new IllegalArgumentException(error);
        }
        Files.createDirectories(root);
        try (var stream = file.getInputStream();
             var input = new MemoryCacheImageInputStream(stream)) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IllegalArgumentException(error);
            }
            var reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!format.equals("jpeg") && !format.equals("png")) {
                    throw new IllegalArgumentException(error);
                }
                reader.setInput(input, true, true);
                if ((long) reader.getWidth(0) * reader.getHeight(0) > 20_000_000) {
                    throw new IllegalArgumentException(error);
                }
                var image = reader.read(0);
                String name = UUID.randomUUID() + "." + format;
                Path path = root.resolve(name);
                deleteIfRolledBack(path);
                try (var output = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)) {
                    if (!ImageIO.write(image, format, output)) {
                        throw new IllegalArgumentException(error);
                    }
                }
                return name;
            } catch (javax.imageio.IIOException ex) {
                throw new IllegalArgumentException(error, ex);
            } finally {
                reader.dispose();
            }
        }
    }

    private void deleteIfRolledBack(Path path) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException e) {
                        log.warn("Не удалось удалить временное фото {}", path, e);
                    }
                }
            }
        });
    }
}
