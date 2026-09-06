package com.stellar.bookmark.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.stellar.bookmark.entity.Bookmark;
import com.stellar.bookmark.entity.BookmarkCategory;
import com.stellar.bookmark.mapper.BookmarkCategoryMapper;
import com.stellar.bookmark.mapper.BookmarkMapper;
import com.stellar.bookmark.vo.BookmarkVO;
import com.stellar.common.BusinessException;
import com.stellar.system.service.SysSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 密藏书签：独立于公开/私有维度的可见性，支持三种访问模式——
 * {@code token}（仅 token 链接，默认）、{@code password}（固定入口 + 密码）、
 * {@code token_password}（token 链接 + 密码）。
 * <p>配置存 {@code sys_setting}：token（随机串，设置页首次打开自动生成、可重置）、
 * password（bcrypt 哈希，非空=启用密码）、mode（访问模式）。
 * 公开接口 {@code @PublicAccess}+限流防爆破，token/sid 无效一律抛 404（防探测，不暴露密藏页存在性）。
 * <p>会话：解锁成功后发随机 sid 存 Redis（{@code secret:sid:{sid}}→token，TTL 7 天），
 * 列表接口校验 sid→当前 token 匹配；重置 token 后旧 sid 在所有模式下自然失效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SecretBookmarkService {

    public static final String MODE_TOKEN = "token";
    public static final String MODE_PASSWORD = "password";
    public static final String MODE_TOKEN_PASSWORD = "token_password";

    private static final String KEY_TOKEN = "secret_bookmark.token";
    private static final String KEY_PASSWORD = "secret_bookmark.password";
    private static final String KEY_MODE = "secret_bookmark.mode";
    private static final String SID_PREFIX = "secret:sid:";
    private static final Duration SID_TTL = Duration.ofDays(7);
    private static final int TOKEN_BYTES = 24;

    private final BookmarkMapper bookmarkMapper;
    private final BookmarkCategoryMapper categoryMapper;
    private final SysSettingService sysSettingService;
    private final StringRedisTemplate stringRedisTemplate;
    private final PasswordEncoder passwordEncoder;
    private final SecureRandom secureRandom = new SecureRandom();

    // ===== 管理：配置 =====

    /** 读取密藏配置；token 为空则自动生成（设置页首次打开触发）。url 按访问模式返回。 */
    public Map<String, Object> config() {
        String token = sysSettingService.get(KEY_TOKEN, null);
        if (!StringUtils.hasText(token)) {
            token = generateToken();
            sysSettingService.set(KEY_TOKEN, token, "密藏书签访问 token");
            log.info("[密藏书签] 首次生成 token");
        }
        String mode = currentMode();
        return Map.of(
                "token", token,
                "mode", mode,
                "needPassword", !MODE_TOKEN.equals(mode),
                "url", MODE_PASSWORD.equals(mode) ? "/bookmarks/secret" : "/bookmarks/secret/" + token
        );
    }

    /** 重置 token：旧 token 与旧 sid 全部失效（sid 校验绑定当前 token，所有模式通用）。 */
    public String resetToken() {
        String token = generateToken();
        sysSettingService.set(KEY_TOKEN, token, "密藏书签访问 token");
        log.info("[密藏书签] 重置 token");
        return token;
    }

    /**
     * 切换访问模式：token / password / token_password。
     * 密码类模式要求已设密码（否则游客会被锁死在门口）；返回携带新 url 供前端刷新链接。
     */
    public Map<String, Object> setMode(String mode) {
        if (!MODE_TOKEN.equals(mode) && !MODE_PASSWORD.equals(mode) && !MODE_TOKEN_PASSWORD.equals(mode)) {
            throw new BusinessException(400, "非法的访问模式");
        }
        if (!MODE_TOKEN.equals(mode) && !StringUtils.hasText(sysSettingService.get(KEY_PASSWORD, null))) {
            throw new BusinessException(400, "该模式需要先设置访问密码");
        }
        sysSettingService.set(KEY_MODE, mode, "密藏书签访问模式");
        log.info("[密藏书签] 切换访问模式为 {}", mode);
        return config();
    }

    /** 设置/清除密码：空=清除（仅 token 模式下才允许清，密码类模式清除会锁死入口）。 */
    public void setPassword(String password) {
        if (StringUtils.hasText(password)) {
            sysSettingService.set(KEY_PASSWORD, passwordEncoder.encode(password), "密藏书签访问密码(bcrypt)");
            log.info("[密藏书签] 设置密码");
        } else {
            if (!MODE_TOKEN.equals(currentMode())) {
                throw new BusinessException(400, "当前访问模式需要密码，请先切换为「仅 token」再清除");
            }
            sysSettingService.set(KEY_PASSWORD, "", "密藏书签访问密码(bcrypt)");
            log.info("[密藏书签] 清除密码");
        }
    }

    // ===== 公开：访问 =====

    /** 校验访问口径；token 类模式验 token（无效 404 防探测）。返回是否需密码。 */
    public boolean needPassword(String token) {
        String mode = currentMode();
        if (MODE_PASSWORD.equals(mode)) {
            return true;
        }
        requireToken(token);
        return !MODE_TOKEN.equals(mode);
    }

    /** 解锁：按模式验 token/密码，成功发 sid 并返回过期时间。失败一律 404 防探测。 */
    public AuthResult auth(String token, String password) {
        String mode = currentMode();
        String storedToken = requireToken(token);
        if (MODE_TOKEN.equals(mode)) {
            // 未设密码模式：token 即凭据，直接发 sid
            return issueSid(storedToken);
        }
        String storedPassword = sysSettingService.get(KEY_PASSWORD, null);
        if (!StringUtils.hasText(storedPassword) || !StringUtils.hasText(password)
                || !passwordEncoder.matches(password, storedPassword)) {
            throw notFound();
        }
        return issueSid(storedToken);
    }

    /** 上锁：使指定 sid 立即失效（删除 Redis key）；token 类模式先验 token，无效返回 404 防探测。 */
    public void lock(String token, String sid) {
        String mode = currentMode();
        String storedToken = requireToken(token);
        String sidToken = stringRedisTemplate.opsForValue().get(SID_PREFIX + sid);
        if (!StringUtils.hasText(sidToken) || !constantTimeEquals(sidToken, storedToken)) {
            throw notFound();
        }
        stringRedisTemplate.delete(SID_PREFIX + sid);
        log.info("[密藏书签] 会话上锁，sid 已作废");
    }

    /** 密藏列表：按模式验 token + sid→当前 token 匹配（重置 token 后旧 sid 全模式失效），返回脱敏（无 note）书签。 */
    public List<BookmarkVO> items(String token, String sid) {
        String mode = currentMode();
        String storedToken = requireToken(token);
        String sidToken = stringRedisTemplate.opsForValue().get(SID_PREFIX + sid);
        if (!StringUtils.hasText(sidToken) || !constantTimeEquals(sidToken, storedToken)) {
            throw notFound();
        }
        List<Bookmark> list = bookmarkMapper.selectList(new LambdaQueryWrapper<Bookmark>()
                .eq(Bookmark::getIsSecret, 1)
                .orderByDesc(Bookmark::getIsPinned)
                .orderByDesc(Bookmark::getCreateTime));
        Map<Long, String> catNameById = categoryMapper.selectList(null).stream()
                .collect(Collectors.toMap(BookmarkCategory::getId, BookmarkCategory::getName, (a, b) -> a));
        return list.stream().map(b -> {
            BookmarkVO vo = new BookmarkVO();
            vo.setId(b.getId());
            vo.setUrl(b.getUrl());
            vo.setTitle(b.getTitle());
            vo.setSummary(b.getSummary());
            vo.setCategoryId(b.getCategoryId());
            vo.setCategoryName(b.getCategoryId() == null ? null : catNameById.get(b.getCategoryId()));
            vo.setIsPublic(b.getIsPublic());
            vo.setIsSecret(b.getIsSecret());
            vo.setIsValid(b.getIsValid());
            vo.setIsPinned(b.getIsPinned());
            vo.setCreateTime(b.getCreateTime());
            vo.setUpdateTime(b.getUpdateTime());
            return vo;
        }).collect(Collectors.toList());
    }

    // ===== 私有 helper =====

    /**
     * 取存储 token；token 类模式额外校验请求 token 一致（无效抛 404 防探测），
     * password 模式跳过请求 token 校验（固定入口无 token）。
     */
    private String requireToken(String requestToken) {
        String stored = sysSettingService.get(KEY_TOKEN, null);
        if (!StringUtils.hasText(stored)) {
            throw notFound();
        }
        if (!MODE_PASSWORD.equals(currentMode()) && !constantTimeEquals(stored, requestToken)) {
            throw notFound();
        }
        return stored;
    }

    /** 当前访问模式（未配置默认 token）。 */
    private String currentMode() {
        String mode = sysSettingService.get(KEY_MODE, MODE_TOKEN);
        return StringUtils.hasText(mode) ? mode : MODE_TOKEN;
    }

    /** 下发结果：sid + 过期时间戳，前端据此展示借阅期，消除双重 TTL 配置。 */
    public record AuthResult(String sid, long expireAt) {
    }

    private AuthResult issueSid(String token) {
        String sid = generateToken();
        long expireAt = System.currentTimeMillis() + SID_TTL.toMillis();
        stringRedisTemplate.opsForValue().set(SID_PREFIX + sid, token, SID_TTL);
        return new AuthResult(sid, expireAt);
    }

    private String generateToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** 常量时间比较，防时序侧信道探测 token。 */
    private boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return java.security.MessageDigest.isEqual(a.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                b.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private BusinessException notFound() {
        return new BusinessException(404, "页面不存在");
    }
}