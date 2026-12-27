package com.wkclz.iam.portal.service;

import cloud.tianai.captcha.application.ImageCaptchaApplication;
import cloud.tianai.captcha.application.vo.ImageCaptchaVO;
import cloud.tianai.captcha.common.constant.CaptchaTypeConstant;
import cloud.tianai.captcha.common.response.ApiResponse;
import cloud.tianai.captcha.validator.common.model.dto.ImageCaptchaTrack;
import com.alibaba.fastjson2.JSON;
import com.wkclz.core.exception.SystemException;
import com.wkclz.iam.portal.bean.resp.PictureCaptchaResp;
import com.wkclz.iam.portal.bean.resp.TianaiCaptchaResp;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 验证码服务 — 图片验证码生成 + Redis 原子校验；TIANAI POW 工作量证明生成 + 二次校验。
 *
 * <p>图片验证码存入 Redis，Key 为 {@code iam:captcha:{captchaId}}，TTL 5min，
 * 校验使用 Redis 的 get-and-delete 实现一次性消费。
 * TIANAI POW 验证码委托 {@link ImageCaptchaApplication}，matching 校验一次性消费，
 * 校验类型取自生成时缓存，POW/滑块自动分流。</p>
 */
@Service
public class CaptchaService {

    private static final Logger log = LoggerFactory.getLogger(CaptchaService.class);

    private static final long CAPTCHA_TTL_MINUTES = 5;
    private static final String REDIS_KEY_PREFIX = "iam:captcha:";
    private static final int CAPTCHA_LENGTH = 4;
    private static final int WIDTH = 120;
    private static final int HEIGHT = 40;
    private static final int FONT_SIZE = 20;
    private static final String CHARACTERS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";

    @Autowired
    private StringRedisTemplate redisTemplate;
    @Autowired
    private ImageCaptchaApplication imageCaptchaApplication;

    public PictureCaptchaResp generate() {
        String captchaCode = generateCaptchaCode();
        String captchaId = UUID.randomUUID().toString().replace("-", "");
        String base64Image = generateCaptchaImage(captchaCode);

        // 存入 Redis，TTL 5min
        String redisKey = REDIS_KEY_PREFIX + captchaId;
        redisTemplate.opsForValue().set(redisKey, captchaCode, CAPTCHA_TTL_MINUTES, TimeUnit.MINUTES);
        log.debug("Captcha generated: captchaId={}", captchaId);

        return new PictureCaptchaResp(captchaId, base64Image);
    }

    public boolean verify(String captchaId, String captchaCode) {
        if (captchaId == null || captchaCode == null) {
            return false;
        }
        String redisKey = REDIS_KEY_PREFIX + captchaId;
        // 原子 get-and-delete，实现一次性消费
        String storedCode = redisTemplate.opsForValue().getAndDelete(redisKey);
        if (storedCode == null) {
            log.debug("Captcha not found or already consumed: captchaId={}", captchaId);
            return false;
        }
        boolean matched = storedCode.equalsIgnoreCase(captchaCode);
        if (!matched) {
            log.debug("Captcha mismatch: captchaId={}, expected={}, actual={}", captchaId, storedCode, captchaCode);
        }
        return matched;
    }

    /**
     * TIANAI POW 工作量证明生成，ImageCaptchaVO JSON 透传（含 id/type 与 data.POW 参数 [difficulty, saltLen, num]，无图片）。
     */
    public TianaiCaptchaResp generateTianai() {
        ApiResponse<ImageCaptchaVO> response = imageCaptchaApplication.generateCaptcha(CaptchaTypeConstant.POW);
        if (!response.isSuccess() || response.getData() == null) {
            log.error("Tianai captcha generate failed: code={}, msg={}", response.getCode(), response.getMsg());
            throw SystemException.of("行为验证码生成失败");
        }
        ImageCaptchaVO vo = response.getData();
        log.info("Tianai captcha generated: captchaId={}, type={}", vo.getId(), vo.getType());

        TianaiCaptchaResp resp = new TianaiCaptchaResp();
        resp.setCaptchaId(vo.getId());
        resp.setCaptchaData(JSON.toJSONString(vo));
        return resp;
    }

    /**
     * TIANAI 验证码二次校验（POW nonce 串 / 滑块 track，按缓存类型自动分流），一次性消费。
     */
    public boolean verifyTianai(String captchaId, String captchaTrack) {
        if (StringUtils.isBlank(captchaId) || StringUtils.isBlank(captchaTrack)) {
            return false;
        }
        try {
            ImageCaptchaTrack track = JSON.parseObject(captchaTrack, ImageCaptchaTrack.class);
            ApiResponse<?> response = imageCaptchaApplication.matching(captchaId, track);
            if (!response.isSuccess()) {
                log.info("Tianai captcha verify failed: captchaId={}", captchaId);
                return false;
            }
            return true;
        } catch (Exception e) {
            log.error("Tianai captcha verify error: captchaId={}", captchaId, e);
            return false;
        }
    }

    // ========== 图形绘制 ==========

    private static String generateCaptchaCode() {
        Random random = new Random();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < CAPTCHA_LENGTH; i++) {
            sb.append(CHARACTERS.charAt(random.nextInt(CHARACTERS.length())));
        }
        return sb.toString();
    }

    private static String generateCaptchaImage(String captchaCode) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, WIDTH, HEIGHT);
        Font font = new Font("Arial", Font.BOLD, FONT_SIZE);
        g.setFont(font);
        drawInterferenceLines(g);
        drawNoisePoints(g);
        drawCaptchaCharacters(g, captchaCode);
        g.dispose();
        return "data:image/png;base64," + imageToBase64(image);
    }

    private static void drawInterferenceLines(Graphics2D g) {
        Random random = new Random();
        g.setColor(Color.LIGHT_GRAY);
        for (int i = 0; i < 5; i++) {
            int x1 = random.nextInt(WIDTH);
            int y1 = random.nextInt(HEIGHT);
            int x2 = random.nextInt(WIDTH);
            int y2 = random.nextInt(HEIGHT);
            g.drawLine(x1, y1, x2, y2);
        }
    }

    private static void drawNoisePoints(Graphics2D g) {
        Random random = new Random();
        for (int i = 0; i < 50; i++) {
            int x = random.nextInt(WIDTH);
            int y = random.nextInt(HEIGHT);
            int radius = random.nextInt(6);
            g.setColor(new Color(random.nextInt(256), random.nextInt(256), random.nextInt(256)));
            g.fillOval(x, y, radius, radius);
        }
    }

    private static void drawCaptchaCharacters(Graphics2D g, String captchaCode) {
        Random random = new Random();
        int charWidth = WIDTH / captchaCode.length();
        for (int i = 0; i < captchaCode.length(); i++) {
            g.setColor(new Color(random.nextInt(100), random.nextInt(100), random.nextInt(100)));
            double angle = random.nextDouble() * 0.4 - 0.2;
            g.rotate(angle, i * charWidth + (double) charWidth / 2, (double) HEIGHT / 2);
            g.drawString(String.valueOf(captchaCode.charAt(i)), i * charWidth + 10, HEIGHT / 2 + 8);
            g.rotate(-angle, i * charWidth + (double) charWidth / 2, (double) HEIGHT / 2);
        }
    }

    private static String imageToBase64(BufferedImage image) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", baos);
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (IOException e) {
            throw SystemException.of("验证码图片生成失败");
        }
    }

}
