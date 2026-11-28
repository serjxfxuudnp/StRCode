package com.shuochen.api;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.shuochen.util.Config;
import com.shuochen.util.T;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/** 网络请求封装：JSON GET/POST + SSE 流式 */
public class Api {

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build();

    public interface Cb {
        void onOk(JsonObject json);
        void onErr(String msg);
    }

    public interface BinCb {
        void onOk(byte[] data);
        void onErr(String msg);
    }

    /** 下载二进制内容 */
    public static void download(Context c, String path, BinCb cb) {
        CLIENT.newCall(req(c, path).get().build()).enqueue(new Callback() {
            @Override public void onFailure(Call call, java.io.IOException e) {
                ui(() -> cb.onErr(T.get(c, "api_err_net")));
            }
            @Override public void onResponse(Call call, Response r) throws java.io.IOException {
                int code = r.code();
                byte[] data = r.body() != null ? r.body().bytes() : new byte[0];
                if (!r.isSuccessful()) {
                    ui(() -> cb.onErr(T.fmt(c, "api_err_download_http", String.valueOf(code))));
                    return;
                }
                ui(() -> cb.onOk(data));
            }
        });
    }

    /** 上传文件（multipart）。folder 为服务器端目标文件夹（可为空），filename 为显示文件名。 */
    public static void upload(Context c, String path, String folder, String filename, byte[] data, Cb cb) {
        MultipartBody.Builder mb = new MultipartBody.Builder().setType(MultipartBody.FORM);
        mb.addFormDataPart("path", folder == null ? "" : folder);
        mb.addFormDataPart("file", filename == null ? "upload.bin" : filename,
                RequestBody.create(MediaType.parse("application/octet-stream"), data));
        CLIENT.newCall(req(c, path).post(mb.build()).build()).enqueue(new Callback() {
            @Override public void onFailure(Call call, java.io.IOException e) {
                ui(() -> cb.onErr(T.get(c, "api_err_net_check")));
            }
            @Override public void onResponse(Call call, Response r) throws java.io.IOException {
                int code = r.code();
                String body = r.body() != null ? r.body().string() : "";
                ui(() -> dispatch(c, cb, code, body));
            }
        });
    }

    private static String url(String path) {
        // 兼容完整 URL（历史数据或旧版服务端可能直接存 http/https 完整地址），
        // 否则按服务端相对路径拼接 BASE
        if (path != null && (path.startsWith("http://") || path.startsWith("https://"))) {
            return path;
        }
        return Config.BASE + path;
    }

    private static Request.Builder req(Context c, String path) {
        return new Request.Builder().url(url(path));
    }

    private static void ui(final Runnable r) {
        MAIN.post(r);
    }

    public static void get(Context c, String path, Cb cb) {
        CLIENT.newCall(req(c, path).get().build()).enqueue(new Callback() {
            @Override public void onFailure(Call call, java.io.IOException e) {
                ui(() -> cb.onErr(T.get(c, "api_err_net_check")));
            }
            @Override public void onResponse(Call call, Response r) throws java.io.IOException {
                int code = r.code();
                String body = r.body() != null ? r.body().string() : "";
                ui(() -> dispatch(c, cb, code, body));
            }
        });
    }

    /**
     * 公开 GET（不带任何令牌 / 客户端标识）。
     * 用于检查更新等公开接口：绝不把用户的 AI 密钥或客户端凭证发给更新服务器。
     * path 为完整 http(s) URL 时直接请求，否则按 BASE 拼接。
     */
    public static void getPublic(Context c, String path, Cb cb) {
        Request.Builder b = new Request.Builder().url(url(path));
        CLIENT.newCall(b.get().build()).enqueue(new Callback() {
            @Override public void onFailure(Call call, java.io.IOException e) {
                ui(() -> cb.onErr(T.get(c, "api_err_net_check")));
            }
            @Override public void onResponse(Call call, Response r) throws java.io.IOException {
                int code = r.code();
                String body = r.body() != null ? r.body().string() : "";
                ui(() -> {
                    if (code < 200 || code >= 300) {
                        cb.onErr(T.fmt(c, "api_err_bad_resp", String.valueOf(code)));
                        return;
                    }
                    dispatch(c, cb, code, body);
                });
            }
        });
    }

    /** 解析响应；非 JSON 或异常时给出带状态码的提示，便于定位 */
    private static void dispatch(Context c, Cb cb, int code, String body) {
        if (body == null || body.trim().isEmpty()) {
            cb.onErr(T.fmt(c, "api_err_empty", String.valueOf(code)));
            return;
        }
        try {
            JsonObject o = JsonParser.parseString(body).getAsJsonObject();
            cb.onOk(o);
        } catch (Exception e) {
            cb.onErr(T.fmt(c, "api_err_bad_resp", String.valueOf(code)));
        }
    }

    public static void post(Context c, String path, String json, Cb cb) {
        RequestBody body = RequestBody.create(JSON, json == null ? "{}" : json);
        CLIENT.newCall(req(c, path).post(body).build()).enqueue(new Callback() {
            @Override public void onFailure(Call call, java.io.IOException e) {
                ui(() -> cb.onErr(T.get(c, "api_err_net_check")));
            }
            @Override public void onResponse(Call call, Response r) throws java.io.IOException {
                int code = r.code();
                String resp = r.body() != null ? r.body().string() : "";
                ui(() -> dispatch(c, cb, code, resp));
            }
        });
    }

    public static void put(Context c, String path, String json, Cb cb) {
        RequestBody body = RequestBody.create(JSON, json == null ? "{}" : json);
        CLIENT.newCall(req(c, path).put(body).build()).enqueue(new Callback() {
            @Override public void onFailure(Call call, java.io.IOException e) {
                ui(() -> cb.onErr(T.get(c, "api_err_net")));
            }
            @Override public void onResponse(Call call, Response r) throws java.io.IOException {
                int code = r.code();
                String resp = r.body() != null ? r.body().string() : "";
                ui(() -> dispatch(c, cb, code, resp));
            }
        });
    }

    public static void delete(Context c, String path, Cb cb) {
        CLIENT.newCall(req(c, path).delete().build()).enqueue(new Callback() {
            @Override public void onFailure(Call call, java.io.IOException e) {
                ui(() -> cb.onErr(T.get(c, "api_err_net")));
            }
            @Override public void onResponse(Call call, Response r) throws java.io.IOException {
                int code = r.code();
                String resp = r.body() != null ? r.body().string() : "";
                ui(() -> {
                    try {
                        JsonObject o = JsonParser.parseString(resp).getAsJsonObject();
                        cb.onOk(o);
                    } catch (Exception e) {
                        cb.onErr(T.get(c, "api_err_bad_resp_plain"));
                    }
                });
            }
        });
    }

    /** SSE 流式监听 */
    public static class SseHandle {
        public Call call;
        public volatile boolean closed = false;
        public void close() {
            closed = true;
            if (call != null) call.cancel();
        }
    }

    public interface SseListener {
        void onEvent(Models.Evt e);
        void onDone();
        void onError();
    }

    public static SseHandle stream(Context c, String path, SseListener l) {
        SseHandle h = new SseHandle();
        final Call[] callBox = new Call[] { CLIENT.newCall(req(c, path).get().build()) };
        h.call = callBox[0];
        new Thread(() -> {
            try (Response r = callBox[0].execute()) {
                if (!r.isSuccessful() || r.body() == null) {
                    ui(() -> { if (!h.closed) l.onError(); });
                    return;
                }
                BufferedReader br = new BufferedReader(new InputStreamReader(r.body().byteStream(), StandardCharsets.UTF_8));
                String line;
                while (!h.closed && (line = br.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty() || line.equals("event:") || line.equals("[DONE]")) continue;
                    if (line.startsWith("data:")) line = line.substring(5).trim();
                    final String data = line;
                    if (data.isEmpty()) continue;
                    try {
                        Models.Evt evt = Models.GSON.fromJson(data, Models.Evt.class);
                        ui(() -> { if (!h.closed) l.onEvent(evt); });
                    } catch (Exception ignored) {}
                }
                ui(() -> { if (!h.closed) l.onDone(); });
            } catch (Exception e) {
                ui(() -> { if (!h.closed) l.onError(); });
            }
        }).start();
        return h;
    }
}
