package com.example.nadeuri.global.config;

import com.example.nadeuri.post.service.PostImageStorage;
import com.example.nadeuri.user.service.ProfileImageStorage;
import jakarta.servlet.MultipartConfigElement;
import org.springframework.boot.web.servlet.MultipartConfigFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;

/**
 * 회원이 올린 파일(프로필 사진, 이야기 사진 5장까지) 설정.
 * - /uploads/profile/**, /uploads/post/** 주소로 서버 폴더의 사진을 보여 준다
 * - 업로드 크기 한도: 화면에서 안내하는 한도(5MB)보다 넉넉하게 잡아서,
 *   조금 큰 파일도 일단 받아 "5MB까지"라고 알려 줄 수 있게 한다
 *   (서버 한도를 넘으면 요청 자체가 깨져서 안내 문구를 보여 줄 수 없기 때문)
 */
@Configuration
public class UploadConfig implements WebMvcConfigurer {

    private final ProfileImageStorage storage;
    private final PostImageStorage postStorage;

    public UploadConfig(ProfileImageStorage storage, PostImageStorage postStorage) {
        this.storage = storage;
        this.postStorage = postStorage;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        add(registry, ProfileImageStorage.URL_PREFIX, storage.directory());
        // 이야기 사진(/uploads/post/**)은 공개 범위를 확인해야 해서 PostPhotoController가 내보낸다
    }

    private static void add(ResourceHandlerRegistry registry, String prefix, Path directory) {
        // 폴더가 아직 없으면 toUri() 끝에 '/'가 붙지 않아서 직접 붙인다 (없으면 폴더로 인식되지 않음)
        String location = directory.toUri().toString();
        if (!location.endsWith("/")) location += "/";
        registry.addResourceHandler(prefix + "**").addResourceLocations(location);
    }

    @Bean
    public MultipartConfigElement multipartConfigElement() {
        MultipartConfigFactory factory = new MultipartConfigFactory();
        factory.setMaxFileSize(DataSize.ofMegabytes(12));
        factory.setMaxRequestSize(DataSize.ofMegabytes(55));
        return factory.createMultipartConfig();
    }
}
