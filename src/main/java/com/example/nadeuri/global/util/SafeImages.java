package com.example.nadeuri.global.util;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Iterator;

/**
 * 압축 폭탄(파일은 작은데 가로·세로가 엄청 큰 그림) 막기.
 * 그림 전체를 풀기 전에 머리 부분에서 가로·세로만 읽어 픽셀 수를 먼저 확인한다.
 */
public final class SafeImages {

    private SafeImages() {
    }

    /** 사진이 너무 클 때 */
    public static class TooLargeException extends IllegalArgumentException {
        public TooLargeException() {
            super("사진이 너무 커요. 더 작은 사진을 골라 주세요.");
        }
    }

    /**
     * @return 그림. 그림이 아니거나 읽지 못하면 null
     * @throws TooLargeException 가로×세로가 maxPixels를 넘을 때 (풀기 전에 막음)
     */
    public static BufferedImage read(InputStream in, long maxPixels) {
        try (ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            if (iis == null) return null;
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) return null;
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, true, true);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > maxPixels) {
                    throw new TooLargeException();
                }
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (TooLargeException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
