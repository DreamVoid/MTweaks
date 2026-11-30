package me.dreamvoid.mtweaks.prefs;

import android.os.SystemClock;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

import me.dreamvoid.mtweaks.utils.Logger;

/**
 * 隐藏分享入口集合的读写入口。
 */
public final class ShareFilterStore {

    public static final String KEY = "key_system_share_filter_activities";
    public static final String FILE_NAME = "share_filter_activities.txt";

    private static final long CACHE_TTL = 1000L;

    private static volatile Set<String> sCached = Set.of();
    private static volatile long sCachedAt = -CACHE_TTL;

    private ShareFilterStore() {
    }

    public static String serialize(Set<String> hidden) {
        StringBuilder builder = new StringBuilder();
        for (String item : hidden) {
            if (item == null || item.isEmpty()) {
                continue;
            }
            builder.append(item).append('\n');
        }
        return builder.toString();
    }

    public static Set<String> parse(String content) {
        if (content == null || content.isEmpty()) {
            return Set.of();
        }
        return Arrays.stream(content.split("\n"))
                .map(String::trim)
                .filter(line -> !line.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * hook 进程读取当前隐藏集合，最多每秒刷新一次。
     *
     * @return 当前隐藏的分享入口集合
     */
    public static Set<String> hidden() {
        long now = SystemClock.elapsedRealtime();
        if (now - sCachedAt < CACHE_TTL) {
            return sCached;
        }
        sCachedAt = now;
        // 远端偏好只有加载时快照，优先读取模块镜像文件。
        Set<String> hidden = null;
        String content = Prefs.readRemoteFile(FILE_NAME);
        if (content != null) {
            hidden = parse(content);
        }
        if (hidden == null) {
            // 文件不可用时退回远端偏好（可能是加载时的旧快照）
            hidden = Prefs.getStringSet(KEY, Set.of());
            if (hidden == null) {
                hidden = Set.of();
            }
        }
        sCached = hidden;
        return hidden;
    }

    /**
     * 模块进程把集合写入共享文件，供 hook 进程即时读取。
     *
     * @param hidden 要隐藏的分享入口集合
     */
    public static void persist(Set<String> hidden) {
        String content = serialize(hidden);
        if (!PrefsSync.writeFile(FILE_NAME, content)) {
            Logger.w("Failed to mirror " + FILE_NAME);
        }
    }

    /**
     * 从本地偏好补写镜像文件，用于偏好被外部修改后的修复。
     */
    public static void persistFromPrefs() {
        Set<String> hidden = Prefs.getStringSet(KEY, Set.of());
        persist(hidden == null ? Set.of() : new HashSet<>(hidden));
    }
}
