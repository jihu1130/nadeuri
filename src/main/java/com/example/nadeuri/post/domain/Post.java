package com.example.nadeuri.post.domain;

import com.example.nadeuri.global.util.Times;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

/** 이야기 글 (V20). 종류에 맞지 않는 값(후기가 아닌데 별점 등)은 change에서 비운다 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "post", indexes = {
        @Index(name = "idx_post_author", columnList = "author_id, id"),
        @Index(name = "idx_post_category", columnList = "category, id"),
        @Index(name = "idx_post_gathering", columnList = "gathering_id")})
public class Post {

    public static final int TITLE_MAX = 100;
    public static final int CONTENT_MAX = 5000;
    public static final int PLACE_MAX = 100;
    public static final int PRICE_MAX = 10_000_000;
    public static final int PHOTO_MAX = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, unique = true, length = 36, updatable = false)
    private String publicId = UUID.randomUUID().toString();

    @Column(name = "author_id", nullable = false, updatable = false)
    private Long authorId;

    /** 글 종류는 만든 뒤 바꾸지 않는다 (거래 글이 후기가 되지 않게) */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20, updatable = false)
    private PostCategory category;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private PostVisibility visibility;

    @Column(nullable = false, length = TITLE_MAX)
    private String title;

    @Column(nullable = false, length = CONTENT_MAX)
    private String content;

    @Column(name = "gathering_id")
    private Long gatheringId;

    @Column(name = "place_name", length = PLACE_MAX)
    private String placeName;

    private Integer rating;

    private Integer price;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "trade_status", length = 20)
    private TradeStatus tradeStatus;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public Post(Long authorId, PostCategory category) {
        this.authorId = authorId;
        this.category = category;
        this.createdAt = Times.now();
    }

    public void change(PostVisibility visibility, String title, String content, Long gatheringId, String placeName,
                       Integer rating, Integer price, TradeStatus tradeStatus) {
        boolean trade = category == PostCategory.TRADE;
        this.visibility = visibility;
        this.title = title;
        this.content = content;
        this.gatheringId = trade ? null : gatheringId;
        this.placeName = placeName;
        this.rating = category == PostCategory.REVIEW ? rating : null;
        this.price = trade ? price : null;
        this.tradeStatus = trade ? (tradeStatus == null ? TradeStatus.SELLING : tradeStatus) : null;
        if (id != null) this.updatedAt = Times.now();
    }

    public void changeTradeStatus(TradeStatus status) {
        if (category == PostCategory.TRADE) this.tradeStatus = status;
    }

    public boolean isTrade() {
        return category == PostCategory.TRADE;
    }

    public boolean isSold() {
        return tradeStatus == TradeStatus.SOLD;
    }

    /** "12,000원", 0원이면 "나눔" */
    public String priceLabel() {
        return price == null ? "" : price == 0 ? "나눔" : String.format("%,d원", price);
    }

    public String stars() {
        return rating == null ? "" : "★".repeat(rating) + "☆".repeat(5 - rating);
    }

    public String link() {
        return "/posts/" + publicId;
    }
}
