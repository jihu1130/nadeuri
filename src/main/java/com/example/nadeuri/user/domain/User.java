package com.example.nadeuri.user.domain;

import com.example.nadeuri.global.util.Times;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 서비스 회원. 가입 경로(provider)와 그 경로에서의 식별값(providerId) 조합이 유일하다.
 * - 카카오:  provider = "kakao", providerId = 카카오 회원번호, password 없음
 * - 구글:    provider = "google", providerId = 구글 sub(계정 고유번호), password 없음
 * - 우리 사이트: provider = "local", providerId = 아이디(소문자), password = BCrypt 해시
 * ("user"는 H2·일부 DB의 예약어라 테이블 이름은 users)
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "users", indexes = @Index(name = "idx_users_nickname", columnList = "nickname"), uniqueConstraints = @UniqueConstraint(
        name = "uk_users_provider", columnNames = {"provider", "provider_id"}))
public class User {

    public static final String PROVIDER_LOCAL = "local";
    public static final String PROVIDER_KAKAO = "kakao";
    public static final String PROVIDER_GOOGLE = "google";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 화면·채팅·(나중에) 프로필 주소에 쓰는 공개 식별자 (무작위 UUID). 순번 id는 DB 안에서만 쓴다 */
    @Column(name = "public_id", nullable = false, unique = true, length = 36, updatable = false)
    private String publicId = UUID.randomUUID().toString();

    @Column(nullable = false, length = 20)
    private String provider;

    @Column(name = "provider_id", nullable = false, length = 64)
    private String providerId;

    /** 우리 사이트 회원만 값이 있다. 평문이 아닌 BCrypt 해시 ({bcrypt}... 형식) */
    @Column(length = 100)
    private String password;

    @Column(nullable = false, length = 50)
    private String nickname;

    @Column(length = 500)
    private String profileImageUrl;

    /** 자기소개 한 줄 (참여자 목록에 보임). 없으면 null */
    @Column(length = BIO_MAX)
    private String bio;

    /** 우리 사이트에서 닉네임을 직접 바꿨으면 true → 소셜 로그인 때 소셜 닉네임으로 덮어쓰지 않는다 */
    @Column(name = "nickname_customized", nullable = false)
    private boolean nicknameCustomized;

    /** 우리 사이트에서 사진을 올리거나 지웠으면 true → 소셜 로그인 때 소셜 사진으로 덮어쓰지 않는다 */
    @Column(name = "photo_customized", nullable = false)
    private boolean photoCustomized;

    /** 프로필의 "내가 연 모임"을 누구에게 보여 줄지 (V13) */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "hosted_visibility", nullable = false, length = 20)
    private Visibility hostedVisibility = Visibility.PUBLIC;

    /** 프로필의 "참여한 모임"(끝난 것만)을 누구에게 보여 줄지 (V13) */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "joined_visibility", nullable = false, length = 20)
    private Visibility joinedVisibility = Visibility.MEMBERS;

    /** 개인 채팅을 누구에게서 받을지 (V19). 모르는 사람의 메시지가 갑자기 오지 않게 처음에는 친구만 */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "dm_policy", nullable = false, length = 20)
    private DmPolicy dmPolicy = DmPolicy.FRIENDS;

    /** 이용 정지가 끝나는 때. null이면 정지 아님 (V21) */
    @Column(name = "suspended_until")
    private LocalDateTime suspendedUntil;

    private LocalDateTime createdAt;

    private LocalDateTime lastLoginAt;

    /** 소셜 로그인 회원 */
    public User(String provider, String providerId, String nickname, String profileImageUrl) {
        this.provider = provider;
        this.providerId = providerId;
        this.nickname = nickname;
        this.profileImageUrl = profileImageUrl;
        this.createdAt = Times.now();
        this.lastLoginAt = this.createdAt;
    }

    /** 우리 사이트(아이디 + 비밀번호) 회원. passwordHash는 반드시 PasswordEncoder로 만든 값 */
    public static User local(String username, String passwordHash, String nickname) {
        User u = new User(PROVIDER_LOCAL, username, nickname, null);
        u.password = passwordHash;
        return u;
    }

    /** 닉네임 끝에 "#숫자 4자리"를 붙여 다른 사람의 번호처럼 보이게 하지 못하게 하는 규칙 */
    public static final String NICKNAME_NO_TAG = "^(?!.*#[0-9]{4}\\s*$).*$";

    /**
     * 닉네임이 같은 사람을 구분하는 숫자 4자리 (예: 하늘#0427). 공개 UUID로 계산하므로 닉네임을 바꿔도 그대로다.
     * 번호가 1만 개뿐이라 닉네임과 번호가 모두 같은 사람이 드물게 있을 수 있다 → 사람을 정할 때는 공개 UUID도 본다.
     */
    public String getTag() {
        return String.format("%04d", Long.parseLong(publicId.substring(0, 8), 16) % 10_000);
    }

    public boolean isLocal() {
        return PROVIDER_LOCAL.equals(provider);
    }

    /**
     * 소셜 로그인할 때마다 소셜 프로필(닉네임, 사진)을 최신으로 맞춘다.
     * 단, 우리 사이트에서 직접 바꾼 항목은 그대로 둔다.
     */
    public void updateProfile(String nickname, String profileImageUrl) {
        if (!nicknameCustomized) this.nickname = nickname;
        if (!photoCustomized) this.profileImageUrl = profileImageUrl;
        this.lastLoginAt = Times.now();
    }

    public static final int NICKNAME_MAX = 20;
    public static final int BIO_MAX = 100;

    /** 프로필 설정: 닉네임·자기소개 바꾸기 (자기소개가 비어 있으면 지운다) */
    public void changeProfile(String nickname, String bio) {
        if (!nickname.equals(this.nickname)) {
            this.nickname = nickname;
            this.nicknameCustomized = true;
        }
        this.bio = (bio == null || bio.isBlank()) ? null : bio;
    }

    /** 프로필 사진 바꾸기. null이면 사진을 지운다 (첫 글자 동그라미로 표시) */
    public void changePhoto(String profileImageUrl) {
        this.profileImageUrl = profileImageUrl;
        this.photoCustomized = true;
    }

    /** 비밀번호 바꾸기 (우리 사이트 회원만). passwordHash는 반드시 PasswordEncoder로 만든 값 */
    public void changePassword(String passwordHash) {
        if (!isLocal()) throw new IllegalStateException("카카오·구글 회원은 비밀번호가 없어요.");
        this.password = passwordHash;
    }

    /** 프로필 설정: 활동 기록 공개 범위 */
    public void changeVisibility(Visibility hosted, Visibility joined) {
        this.hostedVisibility = hosted;
        this.joinedVisibility = joined;
    }

    public void changeDmPolicy(DmPolicy dmPolicy) {
        this.dmPolicy = dmPolicy;
    }

    /** null이면 정지를 푼다 */
    public void suspendUntil(LocalDateTime until) {
        this.suspendedUntil = until;
    }

    public void markLoggedIn() {
        this.lastLoginAt = Times.now();
    }
}
