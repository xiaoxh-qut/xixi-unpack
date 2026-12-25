package com.xixi.unpack;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/**
 * 习习向上解包助手
 *
 * 用法 A（推荐，电脑配合）：
 *   ① 在电脑端跑 xixi_unpack.py --push，会把登录会话推到手机 Download/xixi_session.json
 *   ② 打开本 App → 点「拉取作业列表」→ 选作业序号 → 点「还原第 N 份」
 *
 * 用法 B（纯手机）：
 *   在习习向上 App 里下载好作业包后，本 App 会尝试扫描本机可读位置；
 *   但 Android 11+ 禁止读取其它 App 的 Android/data，需要用户手动把
 *   catalogue_xxx/resource/resource.json 复制到 Download 再扫描。
 */
public class MainActivity extends Activity {

    private TextView status;
    private TextView output;
    private EditText tokenInput;
    private EditText indexInput;
    private Button permBtn;
    private Button listBtn;
    private Button fetchBtn;
    private Button scanBtn;
    private String lastText = "";
    private Uri lastSavedUri = null;
    private Bitmap captchaImg;
    private String captchaUuid = "";
    private EditText mobileInput, userInput, pwdInput, capInput, smsInput;
    private ImageView capView;
    private String token = "";
    private final List<JSONObject> works = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
        refreshPermission();
                if (TokenConfig.MODE.equals("token") && !TokenConfig.TOKEN.isEmpty()) {
            token = TokenConfig.TOKEN;
            tokenInput.setText(token);
            status.setText("状态：已内置 accessToken，正在拉取作业列表…");
            fetchList();
        } else {
            token = PackageParser.readSessionToken();
            if (!token.isEmpty()) {
                tokenInput.setText(token);
                status.setText("状态：已从手机读取登录会话（来自 xixi_session.json）");
            } else {
                status.setText("状态：请用下面的手机号登录，或粘贴 accessToken");
            }
        }
    }

    // ------------------------------------------------------------ UI

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(14), dp(14), dp(10));
        root.setBackgroundColor(Color.WHITE);

        TextView title = text("习习向上解包助手", 21, Color.parseColor("#0A7D3C"));
        title.setPadding(0, 0, 0, dp(6));
        root.addView(title);

        TextView steps = text(stepsText(), 14, Color.parseColor("#333333"));
        steps.setLineSpacing(dp(3), 1.15f);
        steps.setPadding(0, 0, 0, dp(8));
        root.addView(steps);

        TextView loginTitle = text("① 手机号登录（短信验证，其它机器直接用）", 14, Color.parseColor("#0A7D3C"));
        loginTitle.setPadding(0, dp(4), 0, dp(4));
        root.addView(loginTitle);

        LinearLayout rowM = new LinearLayout(this);
        rowM.setOrientation(LinearLayout.HORIZONTAL);
        rowM.addView(label("手机号"), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mobileInput = new EditText(this);
        mobileInput.setHint("11位手机号");
        mobileInput.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        mobileInput.setTextSize(13);
        rowM.addView(mobileInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(rowM);

        LinearLayout rowU = new LinearLayout(this);
        rowU.setOrientation(LinearLayout.HORIZONTAL);
        rowU.addView(label("账号"), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        userInput = new EditText(this);
        userInput.setHint("登录账号");
        userInput.setTextSize(13);
        rowU.addView(userInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(rowU);

        LinearLayout rowP = new LinearLayout(this);
        rowP.setOrientation(LinearLayout.HORIZONTAL);
        rowP.addView(label("密码"), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        pwdInput = new EditText(this);
        pwdInput.setHint("登录密码");
        pwdInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pwdInput.setTextSize(13);
        rowP.addView(pwdInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(rowP);

        LinearLayout rowC = new LinearLayout(this);
        rowC.setOrientation(LinearLayout.HORIZONTAL);
        capView = new ImageView(this);
        capView.setAdjustViewBounds(true);
        capView.setMinimumHeight(dp(44));
        rowC.addView(capView, new LinearLayout.LayoutParams(dp(130), ViewGroup.LayoutParams.WRAP_CONTENT));
        capInput = new EditText(this);
        capInput.setHint("图形码");
        capInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        capInput.setTextSize(13);
        rowC.addView(capInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rowC.addView(button("刷新验证码", v -> loadCaptcha()), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(rowC);

        LinearLayout rowS = new LinearLayout(this);
        rowS.setOrientation(LinearLayout.HORIZONTAL);
        rowS.addView(label("短信码"), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        smsInput = new EditText(this);
        smsInput.setHint("收到的短信验证码");
        smsInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        smsInput.setTextSize(13);
        rowS.addView(smsInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rowS.addView(button("发短信", v -> sendSms()), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(rowS);

        LinearLayout rowL = new LinearLayout(this);
        rowL.setOrientation(LinearLayout.HORIZONTAL);
        rowL.addView(button("② 登录并取 token", v -> doLogin()), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rowL.addView(button("③ 还原作业", v -> fetchSelected()), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(rowL);

        status = text("", 13, Color.parseColor("#555555"));
        status.setPadding(0, 0, 0, dp(6));
        root.addView(status);

        // token 输入
        LinearLayout row0 = new LinearLayout(this);
        row0.setOrientation(LinearLayout.HORIZONTAL);
        row0.addView(label("accessToken"), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        tokenInput = new EditText(this);
        tokenInput.setHint("粘贴 accessToken，或用电脑端工具推送会话");
        tokenInput.setTextSize(12);
        row0.addView(tokenInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(row0);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        listBtn = button("① 拉取作业列表", v -> fetchList());
        scanBtn = button("扫描本机包", v -> scanLocal());
        row1.addView(listBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row1.addView(scanBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(row1);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.addView(label("作业序号"), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        indexInput = new EditText(this);
        indexInput.setHint("如 1");
        indexInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        indexInput.setTextSize(13);
        row2.addView(indexInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        fetchBtn = button("② 还原所选作业", v -> fetchSelected());
        row2.addView(fetchBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f));
        root.addView(row2);

        LinearLayout row3 = new LinearLayout(this);
        row3.setOrientation(LinearLayout.HORIZONTAL);
        permBtn = button("授予存储权限", v -> grantPermission());
        row3.addView(permBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(row3);

        output = text("", 13, Color.parseColor("#111111"));
        output.setTypeface(android.graphics.Typeface.MONOSPACE);
        output.setLineSpacing(dp(2), 1.1f);
        output.setPadding(dp(6), dp(6), dp(6), dp(6));
        output.setBackgroundColor(Color.parseColor("#F4F6F4"));

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(output);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout brow = new LinearLayout(this);
        brow.setOrientation(LinearLayout.HORIZONTAL);
        brow.addView(button("复制答案", v -> {
            if (TextUtils.isEmpty(lastText)) { toast("还没有结果"); return; }
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("答案", lastText));
            toast("已复制到剪贴板");
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        brow.addView(button("保存文件", v -> saveFile()), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        brow.addView(button("微信分享", v -> shareFile()), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(brow);
        return root;
    }

        private String stepsText() {
        if (TokenConfig.MODE.equals("token")) {
            return "用法（已内置账号）：\n"
                    + "① 直接点「拉取作业列表」\n"
                    + "② 输入作业序号 → 点「还原所选作业」\n"
                    + "③ 复制/保存答案\n\n"
                    + "提示：本版内置了账号的 accessToken，装上即用；"
                    + "建议让已有账号的同学使用。";
        }
        return "用法（推荐）：\n"
                + "① 电脑上跑 xixi_unpack.py --push，把登录会话推到手机\n"
                + "② 本 App 点「拉取作业列表」→ 输入序号 → 点「还原所选作业」\n"
                + "③ 复制/保存答案，照着作答\n\n"
                + "提示：Android 11+ 不允许读取其它 App 的 Android/data，"
                + "所以走服务器直接取包，不依赖手机本地文件。";
    }

    private TextView label(String s) {
        TextView t = text(s, 13, Color.parseColor("#555555"));
        t.setPadding(0, 0, dp(6), 0);
        return t;
    }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(l);
        b.setAllCaps(false);
        b.setTextSize(13);
        return b;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    // ------------------------------------------------------------ 动作

    private void refreshPermission() {
        boolean ok = Environment.isExternalStorageManager();
        permBtn.setEnabled(!ok);
        permBtn.setText(ok ? "权限已授予 ✓" : "授予存储权限");
    }

    private void grantPermission() {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            } catch (Exception e2) {
                toast("请到 设置 → 应用 → 特殊权限 → 所有文件访问权限 手动开启");
            }
        }
    }

    private void fetchList() {
        final String tk = tokenInput.getText().toString().trim();
        if (tk.isEmpty()) { toast("请先填 accessToken"); return; }
        token = tk;
        setBusy(true, "正在拉取作业列表…");
        new Thread(() -> {
            try {
                List<JSONObject> list = PackageParser.fetchWorks(tk, 1);
                runOnUiThread(() -> {
                    works.clear();
                    works.addAll(list);
                    StringBuilder sb = new StringBuilder();
                    sb.append("共 ").append(list.size()).append(" 份作业（输入序号还原）\n\n");
                    for (int i = 0; i < list.size(); i++) {
                        JSONObject w = list.get(i);
                        sb.append(String.format("%3d. %s ｜ %s\n", i + 1,
                                w.optString("workName", ""), w.optString("resourceName", "")));
                    }
                    output.setText(sb.toString());
                    status.setText("状态：已拉取 " + list.size() + " 份作业");
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    output.setText("拉取失败：" + e.getMessage());
                    status.setText("状态：失败");
                });
            } finally {
                runOnUiThread(() -> setBusy(false, null));
            }
        }).start();
    }

    private void fetchSelected() {
        if (works.isEmpty()) { toast("请先拉取作业列表"); return; }
        int idx;
        try {
            idx = Integer.parseInt(indexInput.getText().toString().trim()) - 1;
        } catch (Exception e) {
            toast("请输入作业序号");
            return;
        }
        if (idx < 0 || idx >= works.size()) { toast("序号超出范围"); return; }
        JSONObject w = works.get(idx);
        setBusy(true, "正在下载作业包…");
        new Thread(() -> {
            try {
                byte[] plain = PackageParser.fetchPackagePlain(token,
                        w.optString("packageId"), w.optString("cId"),
                        w.optString("versionId"), w.optString("moduleId"));
                String text = PackageParser.parse(plain);
                runOnUiThread(() -> {
                    lastText = text;
                    output.setText(text);
                    status.setText("状态：已还原 " + w.optString("resourceName", ""));
                    saveFile();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    output.setText("还原失败：" + e.getMessage());
                    status.setText("状态：失败");
                });
            } finally {
                runOnUiThread(() -> setBusy(false, null));
            }
        }).start();
    }

    private void scanLocal() {
        setBusy(true, "正在扫描本机…");
        new Thread(() -> {
            try {
                List<File> files = PackageParser.scanLocal();
                StringBuilder sb = new StringBuilder();
                sb.append("扫描到 ").append(files.size()).append(" 个本地包\n");
                for (File f : files) {
                    sb.append("  · ").append(f.getAbsolutePath()).append('\n');
                }
                if (!files.isEmpty()) {
                    sb.append("\n===== 第一个包的答案 =====\n");
                    sb.append(PackageParser.parse(java.nio.file.Files.readAllBytes(files.get(0).toPath())));
                }
                final String txt = sb.toString();
                runOnUiThread(() -> {
                    lastText = txt;
                    output.setText(txt);
                    status.setText("状态：本地扫描完成");
                    saveFile();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    output.setText("扫描失败：" + e.getMessage());
                    status.setText("状态：失败");
                });
            } finally {
                runOnUiThread(() -> setBusy(false, null));
            }
        }).start();
    }

    private void setBusy(boolean busy, String msg) {
        listBtn.setEnabled(!busy);
        fetchBtn.setEnabled(!busy);
        scanBtn.setEnabled(!busy);
        if (msg != null) status.setText("状态：" + msg);
    }

    private void saveFile() {
        saveFile(true);
    }

    private void saveFile(boolean notify) {
        try {
            Uri uri = saveToDownloads();
            if (notify) toast("已保存到「下载/习习答案/" + fileName(uri) + "」（" + lastText.length() + " 字）");
        } catch (Exception e) {
            if (notify) toast("保存失败：" + e.getMessage());
        }
    }

    /** 生成 TXT 存到公共「下载/习习答案」，返回可直接用于分享的 Uri */
    private Uri saveToDownloads() throws Exception {
        if (TextUtils.isEmpty(lastText)) throw new Exception("还没有结果");
        String name = "xixi_answers_" + new java.text.SimpleDateFormat("MMdd_HHmmss",
                java.util.Locale.US).format(new java.util.Date()) + ".txt";
        byte[] data = lastText.getBytes(StandardCharsets.UTF_8);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            android.content.ContentValues cv = new android.content.ContentValues();
            cv.put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name);
            cv.put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/plain");
            cv.put(android.provider.MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/习习答案");
            cv.put(android.provider.MediaStore.Downloads.IS_PENDING, 1);
            Uri uri = getContentResolver().insert(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) throw new Exception("无法在下载目录创建文件");
            boolean ok = false;
            try {
                try (java.io.OutputStream os = getContentResolver().openOutputStream(uri)) {
                    if (os == null) throw new Exception("无法写入文件");
                    os.write(data);
                }
                ok = true;
            } finally {
                cv.clear();
                cv.put(android.provider.MediaStore.Downloads.IS_PENDING, 0);
                getContentResolver().update(uri, cv, null, null);
            }
            if (!ok) throw new Exception("写入失败");
            lastSavedUri = uri;
            return uri;
        }
        File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (!dir.exists()) dir.mkdirs();
        File f = new File(dir, name);
        try (FileOutputStream fos = new FileOutputStream(f)) { fos.write(data); }
        lastSavedUri = Uri.fromFile(f);
        return lastSavedUri;
    }

    private String fileName(Uri uri) {
        try (android.database.Cursor c = getContentResolver().query(uri,
                new String[]{android.provider.MediaStore.MediaColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) { }
        return uri.getLastPathSegment();
    }

    /** 生成 TXT 并用微信「发送给朋友」；没装微信则弹系统分享面板 */
    private void shareFile() {
        try {
            Uri uri = saveToDownloads();
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.putExtra(Intent.EXTRA_SUBJECT, fileName(uri));
            send.putExtra(Intent.EXTRA_TEXT, "习习向上答案（见附件 TXT）");
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            boolean hasWeChat;
            try {
                hasWeChat = getPackageManager().getPackageInfo("com.tencent.mm", 0) != null;
            } catch (android.content.pm.PackageManager.NameNotFoundException e) {
                hasWeChat = false;
            }
            if (hasWeChat) {
                send.setPackage("com.tencent.mm");
                try {
                    startActivity(send);
                    return;
                } catch (Exception ignored) {
                    send.setPackage(null);
                }
            }
            startActivity(Intent.createChooser(send, "分享 TXT 给朋友"));
        } catch (Exception e) {
            toast("分享失败：" + e.getMessage());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshPermission();
    }

    // ------------------------------------------------------------ 登录

    private void loadCaptcha() {
        setBusy(true, "取图形验证码…");
        new Thread(() -> {
            Auth.Result r = Auth.fetchCaptcha();
            runOnUiThread(() -> {
                setBusy(false, null);
                if (r.captcha != null) {
                    captchaImg = r.captcha;
                    captchaUuid = r.uuid;
                    capView.setImageBitmap(captchaImg);
                    status.setText("状态：图形验证码已出，请输入后点「发短信」");
                } else {
                    status.setText("状态：" + r.message);
                }
            });
        }).start();
    }

    private void sendSms() {
        String mobile = mobileInput.getText().toString().trim();
        String cap = capInput.getText().toString().trim();
        if (mobile.isEmpty() || cap.isEmpty()) { toast("请先填手机号和图形码"); return; }
        if (captchaUuid.isEmpty()) { toast("请先刷新图形验证码"); return; }
        setBusy(true, "发送短信中…");
        new Thread(() -> {
            Auth.Result r = Auth.sendSms(mobile, captchaUuid, cap);
            runOnUiThread(() -> {
                setBusy(false, null);
                status.setText("状态：" + (r.ok ? "短信已发送，请填写短信码" : r.message));
                if (r.ok) toast("短信已发送");
            });
        }).start();
    }

    private void doLogin() {
        String mobile = mobileInput.getText().toString().trim();
        String user = userInput.getText().toString().trim();
        String pwd = pwdInput.getText().toString();
        String sms = smsInput.getText().toString().trim();
        if (mobile.isEmpty() || user.isEmpty() || pwd.isEmpty()) { toast("请填手机号、账号、密码"); return; }
        setBusy(true, "登录中…");
        new Thread(() -> {
            StringBuilder log = new StringBuilder();
            if (!sms.isEmpty()) {
                Auth.Result ck = Auth.checkSms(mobile, sms);
                log.append("校验短信码：").append(ck.ok ? "成功" : ck.message).append('\n');
                if (ck.ok) {
                    Auth.Result sp = Auth.setPassword(mobile, sms, pwd);
                    log.append("设置密码：").append(sp.ok ? "成功" : sp.message).append('\n');
                    Auth.Result si = Auth.signIn(mobile, sms, user, pwd);
                    log.append("signIn：").append(si.ok ? "成功" : si.message).append('\n');
                    if (si.ok && !si.token.isEmpty()) {
                        final String t = si.token;
                        runOnUiThread(() -> {
                            tokenInput.setText(t);
                            token = t;
                            lastText = log.toString();
                            output.setText(log + "\n已获得 accessToken：" + t + "\n接下来点「拉取作业列表」");
                            status.setText("状态：登录成功");
                            setBusy(false, null);
                        });
                        return;
                    }
                }
            }
            final Auth.Result lr = Auth.login(mobile, user, pwd);
            log.append("账号密码直登尝试：\n").append(lr.message);
            runOnUiThread(() -> {
                setBusy(false, null);
                if (lr.ok) {
                    tokenInput.setText(lr.token);
                    token = lr.token;
                    lastText = log.toString();
                    output.setText(log + "\n已获得 accessToken：" + lr.token + "\n接下来点「拉取作业列表」");
                    status.setText("状态：登录成功");
                } else {
                    output.setText(log.toString());
                    status.setText("状态：登录未成功（见下方详情）");
                }
            });
        }).start();
    }

}
