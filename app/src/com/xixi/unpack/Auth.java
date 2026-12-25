package com.xixi.unpack;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONObject;

/**
 * 习习向上账号登录：图形验证码 → 短信验证码 → 设置/校验密码 → 取 accessToken。
 *
 * 服务端的 token_captcha 接口会校验 userName/passWord 的“格式”，
 * 这里用返回的报错文案当探针，依次试探不同的编码组合（md5 / 原值 / 嵌套 md5 …），
 * 自动找出账号实际接受的那一种。
 */
public final class Auth {

    public static final String GATEWAY = "https://eapi.ciwong.com/gateway";
    public static final String BRAND_ID = "570678343";
    public static final String CLIENT_ID = "20008";

    public static final class Result {
        public boolean ok;
        public String token = "";
        public String message = "";
        public Bitmap captcha;
        public String uuid = "";
        public String raw = "";
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    // ---------------------------------------------------------- 基础

    public static String md5(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    public static String httpGet(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(45000);
        c.setRequestProperty("User-Agent", "XiXiUpWebStudent/3.3.8.5");
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        byte[] data = in == null ? new byte[0] : readAll(in);
        c.disconnect();
        return new String(data, StandardCharsets.UTF_8);
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return bos.toByteArray();
    }

    // ---------------------------------------------------------- 三步登录

    /** 1) 取图形验证码 */
    public static Result fetchCaptcha() {
        Result r = new Result();
        try {
            r.uuid = java.util.UUID.randomUUID().toString().toUpperCase();
            byte[] png = httpGetBytes(GATEWAY + "/v5/service/get_captcha_code_png?uuid=" + r.uuid);
            r.captcha = BitmapFactory.decodeByteArray(png, 0, png.length);
            r.ok = r.captcha != null;
            if (!r.ok) r.message = "验证码图片解析失败";
        } catch (Exception e) {
            r.message = "取验证码失败：" + e.getMessage();
        }
        return r;
    }

    private static byte[] httpGetBytes(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        byte[] data = in == null ? new byte[0] : readAll(in);
        c.disconnect();
        return data;
    }

    /** 2) 发送短信验证码 */
    public static Result sendSms(String mobile, String uuid, String captchaCode) {
        Result r = new Result();
        try {
            String url = GATEWAY + "/v5/user/sendVerifyCaptchaCode?business_id=" + BRAND_ID
                    + "&mobile=" + enc(mobile) + "&template_id=3&uuid=" + enc(uuid)
                    + "&captchaCode=" + enc(captchaCode);
            JSONObject o = new JSONObject(httpGet(url));
            r.ok = o.optInt("errcode", -1) == 0 || "success".equals(o.optString("msg", ""));
            r.message = o.optString("msg", "");
        } catch (Exception e) {
            r.message = "发送失败：" + e.getMessage();
        }
        return r;
    }

    /** 3a) 校验短信码 */
    public static Result checkSms(String mobile, String smsCode) {
        Result r = new Result();
        try {
            String url = GATEWAY + "/v5/user/checkVerifyAuthCode?business_id=" + BRAND_ID
                    + "&mobile=" + enc(mobile) + "&verify_code=" + enc(smsCode);
            JSONObject o = new JSONObject(httpGet(url));
            r.ok = o.optInt("errcode", -1) == 0;
            r.message = o.optString("msg", "");
        } catch (Exception e) {
            r.message = "校验失败：" + e.getMessage();
        }
        return r;
    }

    /** 3b) 设置密码（服务端接受明文） */
    public static Result setPassword(String mobile, String smsCode, String password) {
        Result r = new Result();
        try {
            String url = GATEWAY + "/v5/user/setPassword?business_id=" + BRAND_ID
                    + "&mobile=" + enc(mobile) + "&verify_code=" + enc(smsCode)
                    + "&password=" + enc(password) + "&confirmPassword=" + enc(password);
            JSONObject o = new JSONObject(httpGet(url));
            r.ok = o.optInt("errcode", -1) == 0;
            r.message = o.optString("msg", "");
        } catch (Exception e) {
            r.message = "设置密码失败：" + e.getMessage();
        }
        return r;
    }

    /** 3c) 短信注册/登录（返回 token） */
    public static Result signIn(String mobile, String smsCode, String username, String password) {
        Result r = new Result();
        try {
            String url = GATEWAY + "/v5/user/signIn?business_id=" + BRAND_ID
                    + "&mobile=" + enc(mobile) + "&verify_code=" + enc(smsCode)
                    + "&username=" + enc(username) + "&password=" + enc(password)
                    + "&confirmPassword=" + enc(password) + "&sex=1&clientId=" + CLIENT_ID;
            r.raw = httpGet(url);
            JSONObject o = new JSONObject(r.raw);
            r.ok = o.optInt("errcode", -1) == 0;
            r.message = o.optString("msg", "");
            JSONObject d = o.optJSONObject("data");
            if (d != null) r.token = d.optString("accessToken", "");
        } catch (Exception e) {
            r.message = "登录失败：" + e.getMessage();
        }
        return r;
    }

    /**
     * 4) 取 token：用报错文案当探针，自动试探账号接受的编码形式。
     * 返回命中的 token；失败则 message 里说明尝试情况。
     */
    public static Result login(String mobile, String username, String password) {
        Result r = new Result();
        StringBuilder tried = new StringBuilder();
        Map<String, String> uCands = new LinkedHashMap<>();
        uCands.put("md5(mobile)", md5(mobile));
        uCands.put("md5(user)", md5(username));
        uCands.put("mobile", mobile);
        uCands.put("user", username);
        Map<String, String> pCands = new LinkedHashMap<>();
        pCands.put("md5(pwd)", md5(password));
        pCands.put("md5(md5(pwd))", md5(md5(password)));
        pCands.put("md5(pwd+md5(mobile))", md5(password + md5(mobile)));
        pCands.put("md5(md5(mobile)+pwd)", md5(md5(mobile) + password));
        pCands.put("pwd", password);

        for (Map.Entry<String, String> ue : uCands.entrySet()) {
            for (Map.Entry<String, String> pe : pCands.entrySet()) {
                String url = GATEWAY + "/oauth/v4/token_captcha?&clientId=" + CLIENT_ID
                        + "&brandId=" + BRAND_ID + "&userName=" + enc(ue.getValue())
                        + "&passWord=" + enc(pe.getValue())
                        + "&appVersionId=3.3.8.5&phoneVersion=PC&OSVersion=Windows&captchaCodeType=1";
                String raw;
                try {
                    raw = httpGet(url);
                } catch (Exception e) {
                    continue;
                }
                String msg = "";
                String token = "";
                try {
                    JSONObject o = new JSONObject(raw);
                    msg = o.optString("msg", "");
                    int ec = o.optInt("errcode", -1);
                    if (ec == 0) {
                        JSONObject d = o.optJSONObject("data");
                        if (d != null) token = d.optString("accessToken", "");
                        if (!token.isEmpty()) {
                            r.ok = true;
                            r.token = token;
                            r.message = "命中：" + ue.getKey() + " + " + pe.getKey();
                            return r;
                        }
                    }
                } catch (Exception ignore) {
                    msg = raw.length() > 60 ? raw.substring(0, 60) : raw;
                }
                tried.append(ue.getKey()).append('+').append(pe.getKey())
                      .append("→").append(msg).append('\n');
            }
        }
        r.message = "全部组合都失败：\n" + tried;
        return r;
    }

    private static String enc(String s) {
        try {
            return java.net.URLEncoder.encode(s == null ? "" : s, "UTF-8");
        } catch (Exception e) {
            return s == null ? "" : s;
        }
    }
}
