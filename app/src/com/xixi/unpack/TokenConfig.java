package com.xixi.unpack;

/**
 * 构建时生成：两种发行模式
 *  - token 模式：内置 accessToken，装上即用（发给同学群的那份）
 *  - login 模式：不内置，走手机号短信登录（自己手机上那份）
 */
public final class TokenConfig {

    /** 内置 accessToken；login 模式为空串 */
    public static final String TOKEN = "%TOKEN%";

    /** 模式标识：token / login */
    public static final String MODE = "%MODE%";

    public static final String BRAND_ID = "570678343";
    public static final String CLIENT_ID = "20008";

    private TokenConfig() {
    }
}
