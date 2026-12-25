package com.xixi.unpack;

import android.os.Environment;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 习习向上（com.ciwong.newspaper）作业包的读取与还原。
 *
 * 两条来源：
 *  1) 本机已下载的明文包（resource.json），出现在 /sdcard/Download 等可读位置；
 *  2) 直接向习习向上服务器发请求（与客户端同款接口）取包：
 *       GET /gateway/v2/studentWork/getUserWorks?...        -> 作业列表
 *       GET /gateway/v2/package/catalogue_info?...         -> 包下载地址
 *       下载 .res（zip）-> 里面 resource/resource.json 就是明文
 */
public final class PackageParser {

    public static final String PKG_ROOT =
            "/sdcard/Android/data/com.ciwong.newspaper/cache/newspaper";
    public static final String PACKAGES_DIR = PKG_ROOT + "/packages";

    public static final String GATEWAY = "https://eapi.ciwong.com/gateway";
    public static final String CLIENT_ID = "20008";
    public static final String BRAND_ID = "570678343";

    /** 会话文件：电脑端工具推送到 /sdcard/Download/xixi_session.json */
    public static final String SESSION_FILE = "/sdcard/Download/xixi_session.json";

    // ------------------------------------------------------------ HTTP

    public static String httpGet(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        c.setRequestProperty("User-Agent", "XiXiUpWebStudent/3.3.8.5");
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        byte[] data = in == null ? new byte[0] : readAll(in);
        c.disconnect();
        if (code >= 400) throw new Exception("HTTP " + code + ": " + new String(data, StandardCharsets.UTF_8));
        return new String(data, StandardCharsets.UTF_8);
    }

    public static byte[] httpGetBytes(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(180000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0");
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        byte[] data = in == null ? new byte[0] : readAll(in);
        c.disconnect();
        if (code >= 400) throw new Exception("HTTP " + code);
        return data;
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return bos.toByteArray();
    }

    // ------------------------------------------------------------ 会话

    /** 从手机上的会话文件读 accessToken（由电脑端工具推送） */
    public static String readSessionToken() {
        File f = new File(SESSION_FILE);
        if (!f.isFile()) return "";
        try {
            String txt = readText(f);
            int i = txt.indexOf("accessToken");
            if (i < 0) return "";
            int colon = txt.indexOf(':', i);
            if (colon < 0) return "";
            int q1 = txt.indexOf('"', colon);
            if (q1 < 0) return "";
            int q2 = txt.indexOf('"', q1 + 1);
            return q2 > q1 ? txt.substring(q1 + 1, q2).trim() : "";
        } catch (Exception e) {
            return "";
        }
    }

    // ------------------------------------------------------------ 作业列表

    /** 取作业列表，返回 [{name, resourceName, packageId, cId, versionId, moduleId}] */
    public static List<JSONObject> fetchWorks(String token, int page) throws Exception {
        String url = GATEWAY + "/v2/studentWork/getUserWorks?pageSize=50&page=" + page
                + "&workMode=3&brandId=" + BRAND_ID + "&clientId=" + CLIENT_ID
                + "&accessToken=" + token;
        String raw = httpGet(url);
        JSONObject root = new JSONObject(raw);
        if (root.optInt("errcode", 0) != 0) {
            throw new Exception("服务端返回 errcode=" + root.optInt("errcode")
                    + " msg=" + root.optString("msg", "")
                    + "（token 可能已过期）");
        }
        JSONObject dataObj = root.optJSONObject("data");
        JSONArray list = dataObj == null ? null : dataObj.optJSONArray("pageList");
        List<JSONObject> out = new ArrayList<>();
        if (list == null) return out;
        for (int i = 0; i < list.length(); i++) {
            JSONObject w = list.optJSONObject(i);
            if (w == null) continue;
            JSONArray contents = w.optJSONArray("workContents");
            if (contents == null || contents.length() == 0) continue;
            JSONObject c = contents.optJSONObject(0);
            if (c == null) continue;
            JSONObject item = new JSONObject();
            item.put("workName", w.optString("workName", ""));
            item.put("resourceName", c.optString("resourceName", ""));
            item.put("packageId", c.optString("packageId", ""));
            item.put("cId", c.optString("cId", ""));
            item.put("versionId", c.optString("versionId", ""));
            item.put("moduleId", c.optString("moduleId", "15"));
            out.add(item);
        }
        return out;
    }

    /** 按 versionId 取包并解出明文 resource.json，返回文件内容 */
    public static byte[] fetchPackagePlain(String token, String packageId, String cId,
                                          String versionId, String moduleId) throws Exception {
        String url = GATEWAY + "/v2/package/catalogue_info?brandId=" + BRAND_ID
                + "&clientId=" + CLIENT_ID + "&accessToken=" + token
                + "&packageId=" + packageId + "&cId=" + cId
                + "&versionId=" + versionId + "&moduleId=" + moduleId;
        JSONObject root = new JSONObject(httpGet(url));
        JSONObject data = root.optJSONObject("data");
        if (data == null) throw new Exception("接口没有返回 data");
        String dl = data.optString("downLoadUrl", "");
        if (dl.isEmpty()) throw new Exception("服务器没给下载地址（该作业可能还没发布）");
        byte[] zip = httpGetBytes(dl);
        java.util.zip.ZipInputStream zin = new java.util.zip.ZipInputStream(
                new java.io.ByteArrayInputStream(zip));
        java.util.zip.ZipEntry e;
        while ((e = zin.getNextEntry()) != null) {
            if (e.getName().endsWith("resource/resource.json")) {
                byte[] out = readAll(zin);
                zin.close();
                return out;
            }
        }
        zin.close();
        throw new Exception("包里没有 resource.json");
    }

    // ------------------------------------------------------------ 本地扫描

    /** 扫描本机可读位置的明文包 */
    public static List<File> scanLocal() {
        List<File> out = new ArrayList<>();
        String[] roots = {"/sdcard/Download", "/sdcard/Documents", "/sdcard/tencent/Download",
                PACKAGES_DIR};
        for (String r : roots) {
            File root = new File(r);
            File[] files = root.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (f.isFile() && f.getName().endsWith("resource.json") && f.length() > 100) {
                    out.add(f);
                } else if (f.isDirectory() && f.getName().startsWith("catalogue_")) {
                    File res = new File(f, "resource/resource.json");
                    if (res.isFile()) out.add(res);
                }
            }
        }
        return out;
    }

    public static String versionIdOf(File resourceJson) {
        try {
            String p = resourceJson.getAbsolutePath();
            int i = p.lastIndexOf("catalogue_");
            if (i < 0) return "";
            String[] parts = p.substring(i + "catalogue_".length()).split("_");
            return parts.length >= 4 ? parts[3] : "";
        } catch (Exception e) {
            return "";
        }
    }

    // ------------------------------------------------------------ 解析

    public static String parse(byte[] jsonBytes) throws Exception {
        JSONObject root = new JSONObject(new String(jsonBytes, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        sb.append("versionId：").append(root.optString("versionId", "")).append('\n');
        sb.append("满分：").append((int) root.optDouble("totalScore", 0))
          .append("    限时：").append(root.optLong("limitTime", 0)).append(" 秒\n");

        JSONArray items = root.optJSONArray("items");
        if (items == null) {
            sb.append("\n（没有 items 字段）\n");
            return sb.toString();
        }

        int no = 0;
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            sb.append("\n================ 大题 ").append(i + 1).append(" ================\n");
            JSONArray qs = item.optJSONArray("questions");
            if (qs == null) continue;

            for (int q = 0; q < qs.length(); q++) {
                JSONObject qq = qs.optJSONObject(q);
                if (qq == null) continue;
                JSONArray tm = qq.optJSONArray("textModule");
                if (tm != null) {
                    for (int t = 0; t < tm.length(); t++) {
                        JSONObject o = tm.optJSONObject(t);
                        if (o == null) continue;
                        String stem = o.optString("questionStem", "").trim();
                        if (!stem.isEmpty()) {
                            sb.append("\n【听力原文】\n").append(stem).append('\n');
                            break;
                        }
                    }
                }
            }

            for (int q = 0; q < qs.length(); q++) {
                JSONObject qq = qs.optJSONObject(q);
                if (qq == null) continue;
                JSONArray children = qq.optJSONArray("children");
                JSONArray options = qq.optJSONArray("options");

                if ((children == null || children.length() == 0) && options != null && options.length() > 0) {
                    String plain = plainOf(options);
                    if (!plain.isEmpty()) {
                        sb.append("\n【朗读原文】（照着读即可，本题无对错）\n").append(plain).append('\n');
                        continue;
                    }
                }

                String stem = optString(qq, "trunk", "body").trim();
                if (!stem.isEmpty() && children != null && children.length() > 0) {
                    sb.append("\n【题干】").append(stem.split("\n")[0].trim()).append('\n');
                }

                if (children != null) {
                    for (int c = 0; c < children.length(); c++) {
                        JSONObject child = children.optJSONObject(c);
                        if (child == null) continue;
                        no++;
                        sb.append('\n').append(no).append(". ")
                          .append(optString(child, "trunk", "body").split("\n")[0].trim()).append('\n');
                        JSONArray copts = child.optJSONArray("options");
                        if (copts != null) {
                            for (int o = 0; o < copts.length(); o++) {
                                JSONObject op = copts.optJSONObject(o);
                                if (op == null) continue;
                                String body = bodyOf(op);
                                if (body.isEmpty()) continue;
                                if (body.startsWith("{")) appendScored(sb, body);
                                else sb.append("   - ").append(body.trim()).append('\n');
                            }
                        }
                    }
                }
            }
        }
        return sb.toString();
    }

    private static String bodyOf(JSONObject option) {
        JSONArray value = option.optJSONArray("value");
        if (value == null || value.length() == 0) return "";
        JSONObject v = value.optJSONObject(0);
        return v == null ? "" : v.optString("body", "");
    }

    private static String plainOf(JSONArray options) {
        for (int i = 0; i < options.length(); i++) {
            JSONObject op = options.optJSONObject(i);
            if (op == null) continue;
            String body = bodyOf(op);
            if (!body.isEmpty() && !body.startsWith("{")) return body.trim();
        }
        return "";
    }

    private static void appendScored(StringBuilder sb, String body) {
        JSONObject j;
        try {
            j = new JSONObject(body);
        } catch (Exception e) {
            sb.append("   - ").append(body).append('\n');
            return;
        }
        String evalType = j.optString("EvalType", "");
        JSONArray ref = j.optJSONArray("Reference");
        if (ref == null) {
            Object ro = j.opt("Reference");
            if (ro instanceof String) {
                try {
                    ref = new JSONObject((String) ro).optJSONArray("answers");
                } catch (Exception ignored) {
                    ref = null;
                }
            } else if (ro instanceof JSONObject) {
                ref = ((JSONObject) ro).optJSONArray("answers");
            }
        }
        if ("en.exam.retell".equals(evalType) || (ref != null && ref.length() > 0)) {
            sb.append("   【转述题】（本题的答案就是下面的范文，任选一段背熟）\n");
            if (ref != null) {
                for (int i = 0; i < ref.length(); i++) {
                    JSONObject a = ref.optJSONObject(i);
                    if (a == null) continue;
                    sb.append("     - 范文").append(i + 1).append("：")
                      .append(a.optString("text", "").trim()).append('\n');
                }
            }
            sb.append("     - 评分词组：").append(groups(j)).append('\n');
            return;
        }
        String[] alts = grammarAlternatives(j.optString("Grammar", ""));
        if (alts.length == 0) {
            sb.append("   - ").append(body.substring(0, Math.min(80, body.length()))).append('\n');
            return;
        }
        String best = bestAlt(alts, positiveGroups(j));
        sb.append("   - ✅ 答案：").append(best).append('\n');
        int shown = 0;
        for (String a : alts) {
            if (a.equals(best) || !sentenceLike(a)) continue;
            if (shown++ >= 4) break;
            sb.append("       其他可接受：").append(a).append('\n');
        }
        sb.append("       评分词组：").append(groups(j)).append('\n');
    }

    private static String[] grammarAlternatives(String grammar) {
        int a = grammar.indexOf("(");
        int b = grammar.lastIndexOf(")");
        if (a < 0 || b <= a) return new String[0];
        List<String> out = new ArrayList<>();
        for (String p : grammar.substring(a + 1, b).split("\\|")) {
            String s = p.trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out.toArray(new String[0]);
    }

    private static List<List<String>> positiveGroups(JSONObject j) {
        List<List<String>> groups = new ArrayList<>();
        JSONArray w = null;
        Object gw = j.opt("GrammarWeight");
        if (gw instanceof JSONArray) {
            w = (JSONArray) gw;
        } else if (gw instanceof String) {
            String txt = ((String) gw).trim();
            try {
                if (txt.startsWith("[")) {
                    w = new JSONArray(txt);
                } else {
                    JSONObject o = new JSONObject(txt);
                    w = o.optJSONArray("weight_struct");
                }
            } catch (Exception ignored) {
                w = null;
            }
        }
        if (w == null) return groups;
        for (int i = 0; i < w.length(); i++) {
            JSONArray grp = w.optJSONArray(i);
            if (grp == null) continue;
            List<String> keys = new ArrayList<>();
            for (int k = 0; k < grp.length(); k++) {
                JSONObject g = grp.optJSONObject(k);
                if (g == null) continue;
                if (g.optDouble("weight", 0) > 0) keys.add(g.optString("key", ""));
            }
            if (!keys.isEmpty()) groups.add(keys);
        }
        return groups;
    }

    private static String groups(JSONObject j) {
        StringBuilder sb = new StringBuilder();
        List<List<String>> pos = positiveGroups(j);
        for (int i = 0; i < pos.size(); i++) {
            if (i > 0) sb.append("；");
            List<String> g = pos.get(i);
            for (int k = 0; k < g.size(); k++) {
                if (k > 0) sb.append("/");
                sb.append(g.get(k));
            }
        }
        return sb.toString();
    }

    private static String bestAlt(String[] alts, List<List<String>> pos) {
        String best = alts[0];
        int bestScore = Integer.MIN_VALUE;
        for (int i = 0; i < alts.length; i++) {
            String a = alts[i];
            int score = 0;
            for (List<String> g : pos) if (contains(a, g)) score += 10;
            if (sentenceLike(a)) score += 5;
            score -= i;
            if (score > bestScore) {
                bestScore = score;
                best = a;
            }
        }
        return best;
    }

    private static boolean sentenceLike(String s) {
        if (s == null || s.isEmpty()) return false;
        int words = s.trim().split("\\s+").length;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!(c >= 'a' && c <= 'z') && !(c >= 'A' && c <= 'Z') && c != ' ' && c != '\'') return false;
        }
        return words >= 2;
    }

    private static boolean contains(String text, List<String> group) {
        String t = " " + text.toLowerCase().replaceAll("[^a-z0-9' ]", " ").replaceAll("\\s+", " ") + " ";
        for (String key : group) {
            String k = key.toLowerCase().trim();
            if (k.isEmpty()) continue;
            if (t.contains(" " + k + " ")) return true;
            String[] words = k.split("\\s+");
            boolean all = true;
            for (String w : words) if (!hasWord(t, w)) { all = false; break; }
            if (all) return true;
        }
        return false;
    }

    private static boolean hasWord(String t, String w) {
        if (w.isEmpty()) return false;
        if (t.contains(" " + w + " ")) return true;
        if (w.length() > 3) {
            String stem = w;
            if (stem.endsWith("ies")) stem = stem.substring(0, stem.length() - 3) + "y";
            else if (stem.endsWith("ing")) stem = stem.substring(0, stem.length() - 3);
            else if (stem.endsWith("ed")) stem = stem.substring(0, stem.length() - 2);
            else if (stem.endsWith("s")) stem = stem.substring(0, stem.length() - 1);
            if (stem.length() >= 3 && t.contains(" " + stem + " ")) return true;
        }
        return false;
    }

    private static String optString(JSONObject o, String key, String field) {
        JSONObject t = o.optJSONObject(key);
        return t == null ? "" : t.optString(field, "");
    }

    private static String readText(File f) throws Exception {
        try (InputStream in = new FileInputStream(f)) {
            return new String(readAll(in), StandardCharsets.UTF_8);
        }
    }

    /** 导出目录：本 App 的外部 files 目录（Android 11+ 必须用 getExternalFilesDir） */
    public static File exportDir(android.content.Context ctx) {
        File d = ctx.getExternalFilesDir(null);
        if (d == null) {
            d = new File(ctx.getFilesDir(), "export");
        }
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static void writeExport(android.content.Context ctx, String name, String content) throws Exception {
        File dir = exportDir(ctx);
        File out = new File(dir, name);
        try (OutputStream os = new FileOutputStreamCompat(out)) {
            os.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** 兼容写法（避免 import 冲突） */
    static class FileOutputStreamCompat extends java.io.FileOutputStream {
        FileOutputStreamCompat(File f) throws Exception {
            super(f);
        }
    }
}
