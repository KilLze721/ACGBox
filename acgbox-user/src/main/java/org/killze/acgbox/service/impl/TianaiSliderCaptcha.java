package org.killze.acgbox.service.impl;

import cloud.tianai.captcha.common.AnyMap;
import cloud.tianai.captcha.common.exception.ImageCaptchaException;
import cloud.tianai.captcha.generator.ImageCaptchaGenerator;
import cloud.tianai.captcha.generator.common.model.dto.ImageCaptchaInfo;
import cloud.tianai.captcha.generator.impl.StandardSliderImageCaptchaGenerator;
import cloud.tianai.captcha.generator.impl.transform.Base64ImageTransform;
import cloud.tianai.captcha.resource.AbstractResourceProvider;
import cloud.tianai.captcha.resource.ResourceProviders;
import cloud.tianai.captcha.resource.common.model.dto.Resource;
import cloud.tianai.captcha.resource.common.model.dto.ResourceMap;
import cloud.tianai.captcha.resource.impl.DefaultImageCaptchaResourceManager;
import cloud.tianai.captcha.resource.impl.LocalMemoryResourceStore;
import cloud.tianai.captcha.resource.impl.provider.FileResourceProvider;
import cloud.tianai.captcha.resource.impl.provider.URLResourceProvider;
import cloud.tianai.captcha.validator.common.model.dto.ImageCaptchaTrack;
import cloud.tianai.captcha.validator.impl.BasicCaptchaTrackValidator;
import lombok.extern.slf4j.Slf4j;
import org.killze.acgbox.exception.WebAuthException;
import org.killze.acgbox.vo.web.WebCaptchaChallengeVO;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;

import static cloud.tianai.captcha.common.constant.CaptchaTypeConstant.SLIDER;
import static cloud.tianai.captcha.generator.impl.StandardSliderImageCaptchaGenerator.TEMPLATE_ACTIVE_IMAGE_NAME;
import static cloud.tianai.captcha.generator.impl.StandardSliderImageCaptchaGenerator.TEMPLATE_FIXED_IMAGE_NAME;

/** 只使用天爱核心库生成滑块和校验轨迹，不使用旧 Spring Boot Starter。 */
@Component
@Slf4j
public class TianaiSliderCaptcha {
    private final JsonMapper json = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
    private final BasicCaptchaTrackValidator validator = new BasicCaptchaTrackValidator();
    private final Semaphore imageSlots = new Semaphore(4);

    /** 开关关闭时不加载图像生成器；首次启用后由当前实例复用。 */
    private static final class GeneratorHolder {
        private static final ImageCaptchaGenerator GENERATOR = createGenerator();
    }

    private static ImageCaptchaGenerator createGenerator() {
        // 1.5.6 的管理器会包装存储；保留可写实例来登记应用自带的资源。
        var store = new LocalMemoryResourceStore();
        var providers = new ResourceProviders();
        providers.deleteResourceProviderByName(URLResourceProvider.NAME);
        providers.deleteResourceProviderByName(FileResourceProvider.NAME);
        var resources = new DefaultImageCaptchaResourceManager(store, providers);
        var background = new LocalBackground();
        resources.registerResourceProvider(background);
        store.addResource(SLIDER, new Resource(background.getName(), "generated"));
        // 拼块形状来自核心库的 Apache-2.0 模板；底图在本地随机绘制。
        for (String name : new String[]{"slider_1", "slider_2"}) {
            String path = "META-INF/cut-image/template/" + name + "/";
            var template = new ResourceMap(name);
            template.put(TEMPLATE_ACTIVE_IMAGE_NAME, new Resource("classpath", path + "active.png"));
            template.put(TEMPLATE_FIXED_IMAGE_NAME, new Resource("classpath", path + "fixed.png"));
            store.addTemplate(SLIDER, template);
        }
        return new StandardSliderImageCaptchaGenerator(resources, new Base64ImageTransform()).init();
    }

    /** 图片和服务端答案分别封装，只有原生 Web SDK 字段可出站。 */
    public Generated generate(String id) {
        if (!imageSlots.tryAcquire()) throw WebAuthException.captchaUnavailable();
        try {
            ImageCaptchaInfo image = GeneratorHolder.GENERATOR.generateCaptchaImage(SLIDER);
            var view = new WebCaptchaChallengeVO(id, image.getType(), image.getBackgroundImage(), image.getTemplateImage(),
                    image.getBackgroundImageWidth(), image.getBackgroundImageHeight(),
                    image.getTemplateImageWidth(), image.getTemplateImageHeight());
            return new Generated(view, validator.generateImageCaptchaValidData(image));
        } catch (RuntimeException | LinkageError exception) {
            // 图像生成不包含用户输入，保留异常以排查本地资源或依赖问题。
            log.warn("滑块图片生成失败", exception);
            throw WebAuthException.captchaUnavailable();
        } finally {
            imageSlots.release();
        }
    }

    /** 将原生 SDK JSON 转为天爱轨迹类型；非法数据不会进入业务动作。 */
    public boolean matches(Map<String, Object> data, Map<String, Object> answer) {
        ImageCaptchaTrack track;
        try {
            track = json.convertValue(data, ImageCaptchaTrack.class);
        } catch (IllegalArgumentException exception) {
            return false;
        }
        if (track == null || track.getBgImageWidth() == null || track.getBgImageWidth() < 1 || track.getBgImageWidth() > 8192
                || track.getStartTime() == null || track.getStopTime() == null ||
                track.getTrackList() == null || track.getTrackList().size() < 10 || track.getTrackList().size() > 3000
                || track.getTrackList().stream().anyMatch(p -> p == null || p.getX() == null || p.getY() == null
                        || p.getT() == null || !Float.isFinite(p.getX()) || !Float.isFinite(p.getY()) || !Float.isFinite(p.getT()))) {
            return false;
        }
        try {
            return validator.valid(track, AnyMap.of(answer)).isSuccess();
        } catch (ImageCaptchaException | IllegalArgumentException exception) {
            return false;
        } catch (RuntimeException | LinkageError exception) {
            throw WebAuthException.captchaUnavailable();
        }
    }

    /** 仅供服务端写入 Redis 的挑战答案不会作为响应序列化。 */
    public record Generated(WebCaptchaChallengeVO view, Map<String, Object> answer) { }

    /** 每张底图由应用绘制，不读取外部 URL 或采用第三方照片。 */
    private static final class LocalBackground extends AbstractResourceProvider {
        private static final int WIDTH = 590;
        private static final int HEIGHT = 360;

        @Override
        public InputStream doGetResourceInputStream(Resource resource) {
            var random = ThreadLocalRandom.current();
            var image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
            var graphics = image.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                graphics.setPaint(new GradientPaint(0, 0, color(random), WIDTH, HEIGHT, color(random)));
                graphics.fillRect(0, 0, WIDTH, HEIGHT);
                for (int index = 0; index < 100; index++) {
                    int x = random.nextInt(-50, WIDTH);
                    int y = random.nextInt(-50, HEIGHT);
                    int size = random.nextInt(8, 80);
                    graphics.setColor(color(random));
                    if (random.nextBoolean()) graphics.fillOval(x, y, size, size);
                    else graphics.fillRoundRect(x, y, size, size, 12, 12);
                }
            } finally {
                graphics.dispose();
            }
            try {
                var output = new ByteArrayOutputStream();
                ImageIO.write(image, "jpeg", output);
                return new ByteArrayInputStream(output.toByteArray());
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        }

        private Color color(ThreadLocalRandom random) {
            return new Color(random.nextInt(32, 240), random.nextInt(32, 240), random.nextInt(32, 240), 200);
        }

        @Override
        public boolean supported(Resource resource) {
            return getName().equals(resource.getType());
        }

        @Override
        public String getName() {
            return "acgbox-generated";
        }
    }
}
