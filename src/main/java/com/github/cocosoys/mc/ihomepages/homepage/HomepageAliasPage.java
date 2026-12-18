package com.github.cocosoys.mc.ihomepages.homepage;

import com.github.cocosoys.mc.soyshttpovermc.web.NetworkPage;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.nio.file.Files;

/**
 * 插件根别名页：{@code /web/plugins/ihomepages/index.html}。
 *
 * <p>每次请求都读取 {@code dist/index.html}（由 {@link HomepageEntryWriter} 在主页切换时重写），
 * {@link #cacheTtlSeconds()} 返回 0，不经过宿主 {@code WebContentCache}：
 * 宿主的 {@code web.cache.pinned} 常见配置含 {@code "/"}，会把所有路径当常驻资源，
 * 导致磁盘热替换与手动页重注册都无法刷新内容。</p>
 */
public final class HomepageAliasPage extends NetworkPage {

    private final File indexFile;
    private final File defaultFile;

    public HomepageAliasPage(Plugin plugin) {
        File dist = new File(plugin.getDataFolder(), "dist");
        this.indexFile = new File(dist, "index.html");
        this.defaultFile = new File(dist, "default.html");
    }

    @Override
    public String name() {
        return "ihomepages-alias-index";
    }

    @Override
    public String path() {
        return "/index.html";
    }

    @Override
    public String contentType() {
        return "text/html; charset=utf-8";
    }

    @Override
    public long cacheTtlSeconds() {
        return 0;
    }

    @Override
    public byte[] load() throws Exception {
        File source = indexFile.isFile() ? indexFile : defaultFile;
        return source.isFile() ? Files.readAllBytes(source.toPath()) : null;
    }
}
