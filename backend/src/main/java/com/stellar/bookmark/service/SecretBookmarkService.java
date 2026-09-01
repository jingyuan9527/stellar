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
 * 密藏书签：独立于公开/私有维度的可见性，仅通过 token 链接可达，可选密码保护。
 * <p>配置存 {@code sys_setting}：token（随机串，设置页首次打开自动生成、可重置）、
 * password（bcrypt 哈希，非空=启用密码）。公开接口 {@code @PublicAccess}+限流防爆破，
 * token/sid 无效一律抛 404（防探测，不暴露密藏页存在性）。
 * <p>会话：密码解锁成功后发随机 sid 存 Redis（{@code secret:sid:{sid}}→token，TTL 7 天），
 * 列表接口校验 token+sid 匹配；重置 token 后旧 sid 因 token 不匹配自然失效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SecretBookmarkService {

    private static final String KEY_TOKEN = "secret_bookmark.token";
    private static final String KEY_PASSWORD = "secret_bookmark.password";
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

    /** 读取密藏配置；token 为空则自动生成（设置页首次打开触发）。 */
    public Map<String, Object> config() {
        String token = sysSettingService.get(KEY_TOKEN, null);
        if (!StringUtils.hasText(token)) {
            token = generateToken();
            sysSettingService.set(KEY_TOKEN, token, "密藏书签访问 token");
            log.info("[密藏书签] 首次生成 token");
        }
        String password = sysSettingService.get(KEY_PASSWORD, null);
        boolean needPassword = StringUtils.hasText(password);
        return Map.of(
                "token", token,
                "needPassword", needPassword,
                "url", "/bookmarks/secret/" + token
        );
    }

    /** 重置 token：旧 token 与旧 sid 全部失效。 */
    public String resetToken() {
        String token = generateToken();
        sysSettingService.set(KEY_TOKEN, token, "密藏书签访问 token");
        log.info("[密藏书签] 重置 token");
        return token;
    }

    /** 设置/清除密码：空=清除（关闭密码保护）；非空=bcrypt 哈希存储。 */
    public void setPassword(String password) {
        if (StringUtils.hasText(password)) {
            sysSettingService.set(KEY_PASSWORD, passwordEncoder.encode(password), "密藏书签访问密码(bcrypt)");
            log.info("[密藏书签] 设置密码");
        } else {
            sysSettingService.set(KEY_PASSWORD, "", "密藏书签访问密码(bcrypt)");
            log.info("[密藏书签] 清除密码");
        }
    }

    // ===== 公开：访问 =====

    /** 校验 token 是否有效；无效抛 404（防探测）。返回是否需密码。 */
    public boolean needPassword(String token) {
        String stored = sysSettingService.get(KEY_TOKEN, null);
        if (!StringUtils.hasText(stored) || !constantTimeEquals(stored, token)) {
            throw notFound();
        }
        return StringUtils.hasText(sysSettingService.get(KEY_PASSWORD, null));
    }

    /** 密码解锁：验 token+密码，成功发 sid 并返回过期时间。 */
    public AuthResult auth(String token, String password) {
        String storedToken = sysSettingService.get(KEY_TOKEN, null);
        if (!StringUtils.hasText(storedToken) || !constantTimeEquals(storedToken, token)) {
            throw notFound();
        }
        String storedPassword = sysSettingService.get(KEY_PASSWORD, null);
        if (!StringUtils.hasText(storedPassword)) {
            // 未设密码：token 即凭据，直接发 sid
            return issueSid(token);
        }
        if (!StringUtils.hasText(password) || !passwordEncoder.matches(password, storedPassword)) {
            throw notFound();
        }
        return issueSid(token);
    }

    /** 上锁：使指定 sid 立即失效（删除 Redis key）；token 无效返回 404 防探测。 */
    public void lock(String token, String sid) {
        String storedToken = sysSettingService.get(KEY_TOKEN, null);
        if (!StringUtils.hasText(storedToken) || !constantTimeEquals(storedToken, token)) {
            throw notFound();
        }
        String sidToken = stringRedisTemplate.opsForValue().get(SID_PREFIX + sid);
        if (!StringUtils.hasText(sidToken) || !constantTimeEquals(sidToken, token)) {
            throw notFound();
        }
        stringRedisTemplate.delete(SID_PREFIX + sid);
        log.info("[密藏书签] 会话上锁，sid 已作废");
    }

    /** 密藏列表：验 token+sid 匹配，返回脱敏（无 note）书签。 */
    public List<BookmarkVO> items(String token, String sid) {
        String storedToken = sysSettingService.get(KEY_TOKEN, null);
        if (!StringUtils.hasText(storedToken) || !constantTimeEquals(storedToken, token)) {
            throw notFound();
        }
        String sidToken = stringRedisTemplate.opsForValue().get(SID_PREFIX + sid);
        if (!StringUtils.hasText(sidToken) || !constantTimeEquals(sidToken, token)) {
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