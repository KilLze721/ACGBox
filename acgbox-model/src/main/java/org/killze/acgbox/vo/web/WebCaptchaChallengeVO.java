package org.killze.acgbox.vo.web;

/** 天爱 1.5.6 Web SDK 的滑块图像字段；不包含坐标或校验参数。 */
public record WebCaptchaChallengeVO(String id, String type, String backgroundImage, String templateImage,
                                    Integer backgroundImageWidth, Integer backgroundImageHeight,
                                    Integer templateImageWidth, Integer templateImageHeight) { }
