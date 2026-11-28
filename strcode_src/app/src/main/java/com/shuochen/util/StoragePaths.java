package com.shuochen.util;

import android.content.Context;
import android.os.Build;
import android.os.Environment;

import java.io.File;

/**
 * AI 本地文件统一存放根目录：/storage/emulated/0/StRCode
 * <p>
 * 结构：
 *   StRCode/Workspace/conv_<对话ID>/   对话项目文件（每个对话一个文件夹，分类清晰）
 *   StRCode/PNG/                       AI 生成图片存放位置
 * <p>
 * 目录不存在时自动创建。Android 11+ 需要“所有文件访问”权限（MANAGE_EXTERNAL_STORAGE），
 * 否则 File 写入系统公共目录会失败；旧版本走 WRITE_EXTERNAL_STORAGE 运行时授权。
 */
public final class StoragePaths {
    private StoragePaths() {}

    /** /storage/emulated/0/StRCode */
    public static File root() {
        return new File(Environment.getExternalStorageDirectory(), "StRCode");
    }

    /** StRCode/Workspace */
    public static File workspaceRoot() {
        return new File(root(), "Workspace");
    }

    /** 指定对话的项目工作区（Workspace/conv_<id>） */
    public static File convWorkspace(long convId) {
        return new File(workspaceRoot(), "conv_" + convId);
    }

    /** 生成图片目录（StRCode/PNG） */
    public static File pngDir() {
        return new File(root(), "PNG");
    }

    /** 创建全部根目录（StRCode / Workspace / PNG），返回是否成功 */
    public static boolean ensureRoots() {
        try {
            File r = root();
            if (!r.exists() && !r.mkdirs()) return false;
            File w = workspaceRoot();
            if (!w.exists() && !w.mkdirs()) return false;
            File p = pngDir();
            if (!p.exists() && !p.mkdirs()) return false;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 是否拥有公共存储写入权限：Android 11+ 看“所有文件访问”，旧版看 WRITE_EXTERNAL_STORAGE */
    public static boolean hasFullAccess(Context c) {
        if (Build.VERSION.SDK_INT >= 30) {
            return Environment.isExternalStorageManager();
        }
        return android.content.pm.PackageManager.PERMISSION_GRANTED ==
                c.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
    }
}