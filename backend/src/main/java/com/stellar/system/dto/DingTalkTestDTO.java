package com.stellar.system.dto;

import lombok.Data;

/**
 * 钉钉通知连通测试入参：取页面表单当前值（未保存也允许测试），不落库。
 */
@Data
public class DingTalkTestDTO {

    private String webhook;

    private String secret;
}