package com.github.cocosoys.mc.ihomepages.homepage;

import com.github.cocosoys.mc.soyshttpovermc.HttpOverMcPlugin;
import com.github.cocosoys.mc.soyshttpovermc.api.SoysHttpOverMcApi;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 主页别名入口：{@code homepage.current} 指向的页面作为
 * {@code /web/plugins/ihomepages/index.html} 的<b>内容</b>直出（不是跳转），
 * 同时写入 {@code dist/_root.html} 供根路径 {@code /} 直出。
 *
 * <p>本地页面（{@code dist/...}、{@code pages-dist/...}）会被注入
 * {@code <base href="目标页目录/">}，使页面内的相对资源（{@code ./assets/...}、
 * {@code ./xxx-assets/...} 等）按目标页自身目录解析；页面里的绝对 API 路径不受影响。</p>
 *
 * <p>远程 URL / 绝对磁盘路径无法直出（资源目录不可控），保留跳转壳：
 * 远程直接跳转，绝对路径先复制为 {@code dist/_external.html} 再跳转。</p>
 */
public final class HomepageEntryWriter {

    /** 入口跳转壳标记：用于区分“运营手写的 index.html”与“插件生成的跳转页”。 */
    public static final String MARKER = "<!-- ihomepages-entry -->";

    /** 默认主页相对路径（相对插件数据目录）。 */
    public static final String DEFAULT_SPEC = "dist/default.html";

    /** 旧版手动别名专用 tag：仅用于清理历史残留，不再用于登记。 */
    public static final String ALIAS_TAG = "ihomepages:alias:index";

    private static final String EXTERNAL_FILE = "_external.html";

    private static final Pattern HEAD_OPEN = Pattern.compile("<head\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern BASE_TAG = Pattern.compile("<base\\b", Pattern.CASE_INSENSITIVE);

    private HomepageEntryWriter() {
    }

    /** 入口应用结果：{@link #html} 是要登记到 index.html 别名的内容。 */
    public static final class Result {
        /** 别名 / 根入口输出内容。 */
        public final String html;
        /** {@code dist/_root.html}（供宿主 web.home 使用）。 */
        public final File rootFile;
        /** true=目标页直出；false=跳转壳（远程/绝对路径/回退）。 */
        public final boolean direct;

        Result(String html, File rootFile, boolean direct) {
            this.html = html;
            this.rootFile = rootFile;
            this.direct = direct;
        }
    }

    /**
     * 插件页面命名空间（如 {@code /web/plugins/ihomepages}），经宿主 toolkit 计算以兼容自定义前缀。
     */
    public static String pagePrefix(JavaPlugin plugin) {
        HttpOverMcPlugin host = HttpOverMcPlugin.getInstance();
        if (host != null) {
            try {
                SoysHttpOverMcApi api = host.getApi();
                if (api != null && api.getToolkit() != null) {
                    String p = api.getToolkit().pageFullPrefix(plugin);
                    if (p != null && !p.isEmpty()) {
                        return p;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return "/web/plugins/" + plugin.getName();
    }

    /**
     * 生成别名内容与 {@code _root.html}。
     *
     * @param spec config.yml 的 homepage.pages.&lt;current&gt; 值
     */
    public static Result apply(JavaPlugin plugin, String spec) {
        File dist = new File(plugin.getDataFolder(), "dist");
        if (!dist.isDirectory()) {
            dist.mkdirs();
        }

        LocalPage local = resolveLocalPage(plugin, spec);
        String html;
        boolean direct = local != null;
        if (local != null) {
            html = injectBase(local.html, local.baseUrl);
            if (html == null) {
                direct = false;
                html = launcher(targetUrl(plugin, spec));
            }
        } else {
            html = launcher(targetUrl(plugin, spec));
        }

        // 文件兜底：即使宿主别名登记失败，index.html 也不会 404
        write(new File(dist, "index.html"), html);
        File root = new File(dist, "_root.html");
        write(root, html);
        // 占位：保证绝对路径页在首次切换前也已被目录登记（运行期新增文件不会补登记）
        File external = new File(dist, EXTERNAL_FILE);
        if (!external.isFile()) {
            write(external, launcher(pagePrefix(plugin) + "/" + DEFAULT_SPEC.substring("dist/".length())));
        }
        return new Result(html, root, direct);
    }

    /** 解析本地页面并读取 HTML；非 {@code dist/}、{@code pages-dist/} 或文件缺失返回 null。 */
    private static LocalPage resolveLocalPage(JavaPlugin plugin, String spec) {
        String rel = normalizeRel(spec);
        if (rel == null) {
            return null;
        }
        if (rel.equals("dist/index.html")) {
            rel = DEFAULT_SPEC;
        }
        boolean inDist = rel.startsWith("dist/");
        if (!inDist && !rel.startsWith("pages-dist/")) {
            return null;
        }
        File file = new File(plugin.getDataFolder(), rel);
        if (!file.isFile()) {
            return null;
        }
        String html;
        try {
            html = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
        // dist 目录托管在插件根，pages-dist 原样托管；据此计算目标页的目录 URL 作为 base
        String servedPath = inDist ? rel.substring("dist/".length()) : rel;
        int slash = servedPath.lastIndexOf('/');
        String dir = slash < 0 ? "" : servedPath.substring(0, slash + 1);
        String baseUrl = pagePrefix(plugin) + "/" + dir;
        return new LocalPage(html, baseUrl);
    }

    /** 计算跳转目标（远程 / 绝对路径 / 回退默认页）。 */
    private static String targetUrl(JavaPlugin plugin, String spec) {
        String prefix = pagePrefix(plugin);
        String fallback = prefix + "/" + DEFAULT_SPEC.substring("dist/".length());
        if (spec == null) {
            return fallback;
        }
        String s = spec.trim().replace('\\', '/');
        if (s.isEmpty()) {
            return fallback;
        }
        if (s.startsWith("http://") || s.startsWith("https://")) {
            return s;
        }
        File f = new File(s);
        if (f.isAbsolute()) {
            String copied = copyExternal(plugin, f, prefix);
            return copied != null ? copied : fallback;
        }
        String copied = copyExternal(plugin, new File(plugin.getDataFolder(), normalizeRel(s)), prefix);
        return copied != null ? copied : fallback;
    }

    private static String normalizeRel(String spec) {
        if (spec == null) {
            return null;
        }
        String s = spec.trim().replace('\\', '/');
        if (s.isEmpty() || s.startsWith("http://") || s.startsWith("https://") || new File(s).isAbsolute()) {
            return null;
        }
        String rel = s.startsWith("./") ? s.substring(2) : s;
        while (rel.startsWith("/")) {
            rel = rel.substring(1);
        }
        return rel.isEmpty() ? null : rel;
    }

    /** 为页面注入 {@code <base>}；页面已有 base 时保持原样。 */
    private static String injectBase(String html, String baseUrl) {
        if (html == null) {
            return null;
        }
        if (BASE_TAG.matcher(html).find()) {
            return html;
        }
        String tag = "<base href=\"" + escapeHtml(baseUrl) + "\">";
        Matcher m = HEAD_OPEN.matcher(html);
        if (m.find()) {
            return html.substring(0, m.end()) + tag + html.substring(m.end());
        }
        return tag + html;
    }

    /** 是否为插件生成的跳转壳（而非直出页面）。 */
    public static boolean isEntryPage(File file) {
        if (file == null || !file.isFile()) {
            return false;
        }
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).contains(MARKER);
        } catch (IOException e) {
            return false;
        }
    }

    private static String copyExternal(JavaPlugin plugin, File src, String prefix) {
        if (src == null || !src.isFile()) {
            return null;
        }
        try {
            File dst = new File(new File(plugin.getDataFolder(), "dist"), EXTERNAL_FILE);
            File parent = dst.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                return null;
            }
            Files.copy(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return prefix + "/" + EXTERNAL_FILE;
        } catch (IOException e) {
            return null;
        }
    }

    private static String launcher(String target) {
        String attr = escapeHtml(target);
        String js = escapeJs(target);
        return "<!doctype html>\n<html lang=\"zh-CN\">\n<head>\n"
                + "<meta charset=\"utf-8\">\n"
                + MARKER + "\n"
                + "<meta http-equiv=\"refresh\" content=\"0;url=" + attr + "\">\n"
                + "<title>正在进入主页…</title>\n"
                + "<script>location.replace(" + js + ");</script>\n"
                + "</head>\n<body></body>\n</html>\n";
    }

    private static String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String escapeJs(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\':
                case '"':
                    sb.append('\\').append(c);
                    break;
                case '<':
                    sb.append("\\u003c");
                    break;
                default:
                    sb.append(c);
            }
        }
        sb.append('"');
        return sb.toString();
    }

    private static void write(File file, String content) {
        try {
            Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // 写失败时保留旧入口页，避免把可访问页面变成 404
        }
    }

    private static final class LocalPage {
        final String html;
        final String baseUrl;

        LocalPage(String html, String baseUrl) {
            this.html = html;
            this.baseUrl = baseUrl;
        }
    }
}
