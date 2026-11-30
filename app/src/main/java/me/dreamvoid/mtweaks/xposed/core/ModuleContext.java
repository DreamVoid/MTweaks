package me.dreamvoid.mtweaks.xposed.core;

/**
 * 传给每个功能的进程上下文。
 */
public record ModuleContext(String packageName, ClassLoader classLoader, boolean systemServer) {
}
