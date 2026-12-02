package com.example.nadeuri.post.controller;

import com.example.nadeuri.global.security.LoginUser;
import com.example.nadeuri.post.service.PostImageStorage;
import com.example.nadeuri.post.service.PostService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/**
 * 이야기 사진. 주소만 알면 누구나 보던 것을 막고, 사진이 붙은 글을 볼 수 있는 사람에게만 보여 준다
 * ("친구만", "나만 보기" 글의 사진이 새지 않게). 볼 수 없으면 404.
 */
@RestController
@RequiredArgsConstructor
public class PostPhotoController {

    /** 저장할 때 만드는 이름 모양 (UUID.jpg). 그 밖의 이름(../ 등)은 받지 않는다 */
    private static final Pattern NAME = Pattern.compile("[0-9a-f-]{36}[.]jpg");

    private final PostService service;
    private final PostImageStorage storage;

    @GetMapping(PostImageStorage.URL_PREFIX + "{name}")
    public ResponseEntity<Resource> photo(@PathVariable String name, @AuthenticationPrincipal LoginUser user) {
        if (!NAME.matcher(name).matches()) return ResponseEntity.notFound().build();
        Long me = user == null ? null : user.getId();
        if (!service.canViewPhoto(me, PostImageStorage.URL_PREFIX + name)) return ResponseEntity.notFound().build();
        Path file = storage.directory().resolve(name);
        if (!Files.isRegularFile(file)) return ResponseEntity.notFound().build();
        return ResponseEntity.ok()
                // 공개 범위가 바뀔 수 있으니 공용 캐시에는 남기지 않는다
                .cacheControl(CacheControl.noCache().cachePrivate())
                .contentType(MediaType.IMAGE_JPEG)
                .body(new FileSystemResource(file));
    }
}
