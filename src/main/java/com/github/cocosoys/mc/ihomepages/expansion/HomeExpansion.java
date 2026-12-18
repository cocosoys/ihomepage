package com.github.cocosoys.mc.ihomepages.expansion;

import com.github.cocosoys.mc.ihomepages.homepage.HomepageAliasPage;
import com.github.cocosoys.mc.ihomepages.spring.controller.HomeApiController;
import com.github.cocosoys.mc.soyshttpovermc.HttpOverMcPlugin;
import com.github.cocosoys.mc.soyshttpovermc.api.SoysExpansion;
import com.github.cocosoys.mc.soyshttpovermc.api.SoysHttpOverMcApi;
import com.github.cocosoys.mc.soyshttpovermc.web.WebRegistry;
import lombok.CustomLog;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 主页 SoysExpansion（双 Expansion 方案 P 的主页实例）：
 * <ul>
 *   <li>托管手写 HTML 前端（{@code dist/}）到 {@code /web/plugins/ihomepages/}，
 *       磁盘 {@code plugins/ihomepages/dist/} 优先（惰性登记、支持热替换），jar 回退；</li>
 *   <li>额外托管 {@code pages-dist/} 到 {@code /web/plugins/ihomepages/pages-dist/}，
 *       让各玩法主页的相对资源按自身目录解析；</li>
 *   <li>收编 {@link HomeApiController} 端点到 {@code /api/plugins/ihomepages/...}
 *       （原 {@code registerController} 正常登记语义，宿主自动补插件前缀）；</li>
 *   <li>页面规则（indexRule/spaFallback）<b>唯一所有者</b>——另一实例（ErpExpansion）
 *       不得调用 super.registerPages() / 修改这两项规则，否则按插件名互覆。</li>
 * </ul>
 *
 * <p>手写多页 HTML 非 SPA：{@code spaFallback()=false}（无扩展名路径未命中保持 404，
 * 避免被吞成 index.html）。</p>
 */
@CustomLog
public class HomeExpansion extends SoysExpansion {

    private final HomeApiController homeApiController;

    public HomeExpansion(HomeApiController homeApiController) {
        this.homeApiController = homeApiController;
    }

    @Override
    public String getIdentifier() {
        return "ihomepages";
    }

    /** 主页前端资源目录（磁盘 plugins/ihomepages/dist/ 优先，jar 回退）。 */
    @Override
    protected String resourceRoot() {
        return "dist";
    }

    /** 手写多页 HTML，非 SPA → 关闭回退。 */
    @Override
    protected boolean spaFallback() {
        return false;
    }

    // indexFile() 默认 "index"：/web/plugins/ihomepages → index.html，无需覆写

    /**
     * 页面托管：{@code dist/} 仍挂在插件根；额外把 {@code pages-dist/} 挂到
     * {@code /web/plugins/ihomepages/pages-dist/}，使各玩法主页（landing / tower / …）的
     * 相对资源（{@code ./assets/...}）能按自身目录解析。
     */
    @Override
    protected boolean registerPages() {
        if (!super.registerPages()) {
            return false;
        }
        Plugin o = getOwner();
        SoysHttpOverMcApi a = getApi();
        if (o == null || a == null) {
            return false;
        }
        try {
            File disk = new File(o.getDataFolder(), "pages-dist");
            Set<WebRegistry.Entry> extra;
            if (disk.isDirectory()) {
                extra = a.getWebPage().registerDirectory(o, "/pages-dist", disk);
            } else {
                extra = a.getWebPage().registerResourceDirectory(o, "/pages-dist",
                        o.getClass().getClassLoader(), "pages-dist");
            }
            String t = "expansion:" + getIdentifier();
            if (extra != null) {
                for (WebRegistry.Entry e : extra) {
                    e.tags.add(t);
                }
            }
            registerAliasIndex(o, a);
            return true;
        } catch (Exception ex) {
            log.warnT("ihomepages.mhp.pages-dist-fail", "pages-dist 页面托管失败: {0}", ex.getMessage());
            return false;
        }
    }

    /**
     * 把 {@code dist/index.html} 目录条目替换为动态别名页（NetworkPage，TTL=0）：
     * 宿主常见配置 {@code web.cache.pinned: ["/"]} 会把所有路径当常驻资源，
     * 手动页/磁盘文件都无法热替换；NetworkPage 不经过 {@code WebContentCache}，
     * 每次请求读取最新的 {@code dist/index.html}，实现主页热切换。
     */
    private void registerAliasIndex(Plugin o, SoysHttpOverMcApi a) {
        WebRegistry reg = HttpOverMcPlugin.getInstance() == null
                ? null : HttpOverMcPlugin.getInstance().getWebRegistry();
        if (reg == null) {
            return;
        }
        String indexPath = a.getToolkit().pageFullPrefix(o) + "/index.html";
        WebRegistry.Entry old = reg.resolve("GET", indexPath);
        if (old != null && old.tags != null) {
            try {
                old.tags.add("ihomepages:dir-index");
                reg.unregisterByTag("ihomepages:dir-index");
            } catch (UnsupportedOperationException ignored) {
                // tags 不可变时保持原目录条目；NetworkPage 仍会尝试登记
            }
        }
        reg.registerNetworkPage(o.getName(), new HomepageAliasPage(o), true, null,
                java.util.Collections.singletonList("expansion:" + getIdentifier()));
    }

    /**
     * 扩展声明页（SOYScore 1.5.2 新增）：把本插件用户可打开的 HTML 页面入口申报到
     * {@code /soyshttp pages} 的无参视图。声明页仅用于检索展示，不参与内容伺服、
     * 缓存与权限判定。本方法由 {@code super.registerPages()} 在托管 dist 后自动调用。
     */
    @Override
    protected void registerDeclaredPages() {
        // 主页入口（dist/index.html，运行时由 HomepageAliasPage 动态伺服）
        declarePage("/index.html", "生电公益服 · 主页入口");
        // 各玩法主页（pages-dist/<主题>/index.html，说明取页面真实标题）
        declarePage("/pages-dist/landing/index.html", "区块世界");
        declarePage("/pages-dist/tower/index.html", "魔塔");
        declarePage("/pages-dist/pixel/index.html", "神奇宝贝");
        declarePage("/pages-dist/tech/index.html", "科技");
        declarePage("/pages-dist/magic/index.html", "魔法");
        declarePage("/pages-dist/multiverse/index.html", "多世界");
        declarePage("/pages-dist/rpg/index.html", "属性 RPG");
        declarePage("/pages-dist/dragonball/index.html", "龙珠 C · 龟派气功单镜头爆发");
        declarePage("/pages-dist/naruto/index.html", "火影 C · 开眼→万花筒→须佐能乎");
        declarePage("/pages-dist/blockworld/index.html", "混合 mod · 末地传送门 · 多世界轮播");
        declarePage("/pages-dist/gallery/index.html", "混合 mod · 龙珠 VS 火影 · 终极对决");
        declarePage("/pages-dist/oriental/index.html", "方块世界");
        declarePage("/pages-dist/dragonball-new/index.html", "龙珠 C · 龟派气功单镜头爆发（新版）");
    }

    /** 主页 API：正常登记自动补 /api/plugins/ihomepages/ 前缀。 */
    @Override
    protected List<Object> buildControllers() {
        List<Object> list = new ArrayList<>();
        list.add(homeApiController);
        return list;
    }
}
