package com.example.nadeuri.post.dto;

import com.example.nadeuri.post.domain.Post;
import com.example.nadeuri.post.domain.PostCategory;
import com.example.nadeuri.post.domain.PostVisibility;
import com.example.nadeuri.post.domain.TradeStatus;
import jakarta.validation.constraints.*;

import java.util.List;

/**
 * 이야기 글쓰기·고치기 폼. gathering과 tags는 공개 UUID.
 * 종류마다 필요한 값(후기의 모임, 거래의 가격)은 PostService가 확인한다. 고칠 때 category는 무시한다.
 */
public record PostForm(
        @NotNull(message = "글 종류를 골라 주세요.") PostCategory category,
        @NotNull(message = "공개 범위를 골라 주세요.") PostVisibility visibility,
        @NotBlank(message = "제목을 적어 주세요.")
        @Size(max = Post.TITLE_MAX, message = "제목은 100자까지 쓸 수 있어요.") String title,
        // 브라우저는 줄바꿈을 두 글자(\r\n)로 보내므로 넉넉히 받고, 글자 수는 PostService가 정리한 뒤 센다
        @NotBlank(message = "내용을 적어 주세요.")
        @Size(max = Post.CONTENT_MAX * 2, message = "내용은 5000자까지 쓸 수 있어요.") String content,
        String gathering,
        @Size(max = Post.PLACE_MAX, message = "장소 이름은 100자까지 쓸 수 있어요.") String placeName,
        @Min(value = 1, message = "별점은 1~5점이에요.") @Max(value = 5, message = "별점은 1~5점이에요.") Integer rating,
        @Min(value = 0, message = "가격은 0원부터 적어 주세요.")
        @Max(value = Post.PRICE_MAX, message = "가격은 1,000만 원까지 적을 수 있어요.") Integer price,
        TradeStatus tradeStatus,
        // 함께한 사람 태그: 모임 정원(50명)까지. 하나마다 DB를 찾으므로 끝없이 받지 않는다
        @Size(max = 50, message = "태그는 50명까지 할 수 있어요.") List<String> tags,
        @Size(max = 5, message = "사진은 5장까지예요.") List<Long> removePhotos
) {
    public static PostForm empty(PostCategory category, String gathering) {
        return new PostForm(category, PostVisibility.PUBLIC, null, null, gathering, null, null, null, null, List.of(), List.of());
    }

    public static PostForm of(Post p, String gathering, List<String> tags) {
        return new PostForm(p.getCategory(), p.getVisibility(), p.getTitle(), p.getContent(), gathering, p.getPlaceName(),
                p.getRating(), p.getPrice(), p.getTradeStatus(), tags, List.of());
    }
}
