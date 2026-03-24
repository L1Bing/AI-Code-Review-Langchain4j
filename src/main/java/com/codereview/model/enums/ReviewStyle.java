package com.codereview.model.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 审查风格枚举
 */
@Getter
@RequiredArgsConstructor
public enum ReviewStyle {

    /** 专业风格 */
    PROFESSIONAL("professional", "专业", "使用标准的工程术语，保持专业严谨"),

    /** 毒舌风格 */
    SARCASTIC("sarcastic", "毒舌", "大胆使用讽刺性语言，但确保技术指正准确"),

    /** 温和风格 */
    GENTLE("gentle", "温和", "多用建议、可以考虑等温和措辞"),

    /** 幽默风格 */
    HUMOROUS("humorous", "幽默", "在技术点评中加入适当幽默元素，合理使用Emoji");

    /** 风格代码 */
    private final String code;

    /** 中文名称 */
    private final String displayName;

    /** 风格描述 */
    private final String description;

    /**
     * 根据代码获取枚举值
     * @param code 风格代码
     * @return 对应的枚举值，找不到返回 PROFESSIONAL
     */
    public static ReviewStyle fromCode(String code) {
        if (code == null || code.isBlank()) {
            return PROFESSIONAL;
        }
        for (ReviewStyle style : values()) {
            if (style.code.equalsIgnoreCase(code)) {
                return style;
            }
        }
        return PROFESSIONAL;
    }
}
