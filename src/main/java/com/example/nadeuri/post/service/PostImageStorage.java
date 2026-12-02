package com.example.nadeuri.post.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import com.example.nadeuri.global.util.SafeImages;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * 이야기 사진 저장소. 긴 변을 MAX_SIDE로 줄여 JPG로 다시 저장한다.
 * 다시 저장하면서 촬영 위치 같은 정보(EXIF)가 빠지고, 그림이 아닌 파일은 거절된다 (ProfileImageStorage와 같은 생각).
 * 주소는 무작위 UUID라 짐작할 수 없지만, 주소를 아는 사람은 로그인 없이 볼 수 있다.
 */
@Component
public class PostImageStorage {

    public static final String URL_PREFIX = "/uploads/post/";
    public static final long MAX_BYTES = 10L * 1024 * 1024;
    static final int MAX_SIDE = 1600;
    private static final int MAX_SOURCE_PIXELS = 40_000_000;

    private final Path dir;

    public PostImageStorage(@Value("${nadeuri.upload-dir:uploads}") String uploadDir) {
        this.dir = Path.of(uploadDir, "post").toAbsolutePath().normalize();
    }

    public Path directory() {
        return dir;
    }

    /** @throws IllegalArgumentException 너무 큰 파일, 그림이 아닌 파일 */
    public String store(MultipartFile file) {
        if (file.getSize() > MAX_BYTES) {
            throw new IllegalArgumentException("사진은 한 장에 10MB까지 올릴 수 있어요.");
        }
        BufferedImage source;
        try (InputStream in = file.getInputStream()) {
            source = SafeImages.read(in, MAX_SOURCE_PIXELS); // 가로·세로를 먼저 보고 풀어서 압축 폭탄을 막는다
        } catch (IOException e) {
            source = null;
        }
        if (source == null) {
            throw new IllegalArgumentException("JPG, PNG, GIF 사진만 올릴 수 있어요.");
        }
        if ((long) source.getWidth() * source.getHeight() > MAX_SOURCE_PIXELS) {
            throw new IllegalArgumentException("사진이 너무 커요. 더 작은 사진을 골라 주세요.");
        }
        String name = UUID.randomUUID() + ".jpg";
        try {
            Files.createDirectories(dir);
            if (!ImageIO.write(shrink(source), "jpeg", dir.resolve(name).toFile())) {
                throw new IllegalStateException("사진을 저장하지 못했어요.");
            }
        } catch (IOException e) {
            throw new UncheckedIOException("이야기 사진 저장 실패", e);
        }
        return URL_PREFIX + name;
    }

    public void delete(String url) {
        if (url == null || !url.startsWith(URL_PREFIX)) return;
        String name = url.substring(URL_PREFIX.length());
        if (!name.matches("[0-9a-f-]{36}\\.jpg")) return;   // 우리가 만든 이름만 (경로 조작 방지)
        try {
            Files.deleteIfExists(dir.resolve(name));
        } catch (IOException ignored) {
            // 파일이 남아도 화면에는 더 이상 쓰이지 않는다
        }
    }

    private static BufferedImage shrink(BufferedImage src) {
        double ratio = Math.min(1.0, (double) MAX_SIDE / Math.max(src.getWidth(), src.getHeight()));
        int w = Math.max(1, (int) Math.round(src.getWidth() * ratio));
        int h = Math.max(1, (int) Math.round(src.getHeight() * ratio));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, w, h);
            g.drawImage(src, 0, 0, w, h, null);
        } finally {
            g.dispose();
        }
        return out;
    }
}
