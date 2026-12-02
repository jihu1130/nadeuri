package com.example.nadeuri.global;

import com.example.nadeuri.global.util.SafeImages;
import com.example.nadeuri.post.service.PostImageStorage;
import com.example.nadeuri.user.service.ProfileImageStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.zip.CRC32;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 가로·세로만 엄청 큰 그림(압축 폭탄)은 풀기 전에 막는다 */
class SafeImagesTest {

    @TempDir Path dir;

    /** 머리(IHDR)만 있는 50000×50000 PNG. 실제로 풀면 메모리 수 GB가 필요하다 */
    private static byte[] hugePngHeader() {
        ByteBuffer ihdr = ByteBuffer.allocate(13);
        ihdr.putInt(50_000).putInt(50_000).put((byte) 8).put((byte) 2).put((byte) 0).put((byte) 0).put((byte) 0);
        ByteBuffer out = ByteBuffer.allocate(8 + 12 + 13);
        out.put(new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'});
        out.putInt(13).put("IHDR".getBytes());
        out.put(ihdr.array());
        CRC32 crc = new CRC32();
        crc.update("IHDR".getBytes());
        crc.update(ihdr.array());
        out.putInt((int) crc.getValue());
        return out.array();
    }

    @Test
    void 가로세로가_너무_크면_풀기_전에_막는다() {
        assertThatThrownBy(() -> SafeImages.read(new ByteArrayInputStream(hugePngHeader()), 40_000_000))
                .isInstanceOf(SafeImages.TooLargeException.class);
    }

    @Test
    void 이야기_사진과_프로필_사진_모두_막는다() {
        MockMultipartFile bomb = new MockMultipartFile("f", "a.png", "image/png", hugePngHeader());
        assertThatThrownBy(() -> new PostImageStorage(dir.toString()).store(bomb))
                .hasMessageContaining("너무 커요");
        assertThatThrownBy(() -> new ProfileImageStorage(dir.toString()).store(bomb))
                .hasMessageContaining("너무 커요");
    }

    @Test
    void 보통_사진과_그림이_아닌_파일() throws Exception {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(30, 20, BufferedImage.TYPE_INT_RGB), "png", png);
        BufferedImage img = SafeImages.read(new ByteArrayInputStream(png.toByteArray()), 40_000_000);
        assertThat(img.getWidth()).isEqualTo(30);
        assertThat(SafeImages.read(new ByteArrayInputStream("hello".getBytes()), 40_000_000)).isNull();
    }
}
