package com.github.cocosoys.mc.ihomepages;

import lombok.CustomLog;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import com.github.cocosoys.mc.soyshttpovermc.HttpOverMcPlugin;
import com.github.cocosoys.mc.soyshttpovermc.api.SoysHttpOverMcApi;
import com.github.cocosoys.mc.soyshttpovermc.i18n.I18n;
import com.github.cocosoys.mc.ihomepages.api.HomeApi;
import com.github.cocosoys.mc.ihomepages.api.impl.HomeApiImpl;
import com.github.cocosoys.mc.ihomepages.action.WebActionExecutor;
import com.github.cocosoys.mc.ihomepages.action.WebActionManager;
import com.github.cocosoys.mc.ihomepages.action.config.ActionConfigValidator;
import com.github.cocosoys.mc.ihomepages.action.exec.CommandClassifier;
import com.github.cocosoys.mc.ihomepages.action.exec.CommandRunner;
import com.github.cocosoys.mc.ihomepages.action.queue.ActionClaimStore;
import com.github.cocosoys.mc.ihomepages.action.queue.OfflineTaskQueue;
import com.github.cocosoys.mc.ihomepages.config.HomepagesConfigReloader;
import com.github.cocosoys.mc.ihomepages.config.IHomeConfigExporter;
import com.github.cocosoys.mc.ihomepages.config.JsonHomeConfigExporter;
import com.github.cocosoys.mc.ihomepages.spring.impl.MainConfigReader;
import com.github.cocosoys.mc.ihomepages.config.YamlHomeConfigSource;
import com.github.cocosoys.mc.ihomepages.spring.controller.ErpConfigController;
import com.github.cocosoys.mc.ihomepages.spring.impl.HomepagesConfigServiceImpl;
import com.github.cocosoys.mc.ihomepages.spring.service.IHomepagesConfigService;
import com.github.cocosoys.mc.ihomepages.homepage.HomepageRegistry;
import com.github.cocosoys.mc.ihomepages.homepage.HomepageState;
import com.github.cocosoys.mc.ihomepages.homepage.HomepageEntryWriter;
import com.github.cocosoys.mc.ihomepages.command.HomepageSubCommand;
import com.github.cocosoys.mc.ihomepages.spring.controller.ErpHomepageController;
import com.github.cocosoys.mc.ihomepages.spring.controller.HomeApiController;
import com.github.cocosoys.mc.ihomepages.spring.impl.ErpHomepageServiceImpl;
import com.github.cocosoys.mc.ihomepages.spring.service.IErpHomepageService;
import com.github.cocosoys.mc.ihomepages.listener.ActionPendingListener;
import com.github.cocosoys.mc.ihomepages.expansion.*;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * 自定义主页插件（独立插件，软依赖 SOYSHTTPOverMC）。
 *
 * <p>设计极简：本插件只<b>记录不同位置的页面</b>（相对/绝对路径或网络 URL），并把当前主页的位置
 * 写入 SOYSHTTPOverMC 的 {@code pages.yml} 的 {@code web.home}，由框架的 {@code web.home} 机制伺服；
 * <b>不持有/不存储网页字节内容</b>，也不把 HTML 塞进 {@code GET /} 路由。</p>
 *
 * <p>{@link #onEnable()}：读逻辑配置 → 读本插件 config.yml 的主页位置映射 →
 * 把当前主页位置应用到 web.home → 经宿主 API 门面注册 /soyshttp homepage 子指令、
 * /api/plugins/ihomepages/homepage/* 接口（宿主按注册规范自动附加插件命名空间前缀）与 reload 钩子。
 * 与 SOYSHTTPOverMC 的耦合收敛到：宿主实例 {@link HttpOverMcPlugin}（softdepend）+ API 门面 {@link SoysHttpOverMcApi}。</p>
 */
@CustomLog
public final class MyHomePages extends JavaPlugin {

    private static volatile HomeApi homeApi;

    /** 单例引用：供静态工具方法（启动入口生成 / 入口应用）取本插件数据目录。 */
    private static volatile MyHomePages instance;

    /** 语言源是否已注册（进程内幂等：插件 reload 不重复注册，避免宿主语言源列表膨胀）。 */
    private static volatile boolean langRegistered = false;

    /** 公开首页门面：初始化完成后方可用；未初始化或自定义主页被禁用时为 null。 */
    public static HomeApi getHomeApi() {
        return homeApi;
    }

    @Override
    public void onEnable() {
        instance = this;
        // 宿主必须在运行时已加载（softdepend 通常保证先加载；此处在多个启动路径下兜底校验）
        HttpOverMcPlugin host = HttpOverMcPlugin.getInstance();
        if (host == null || Bukkit.getPluginManager().getPlugin("SOYSHTTPOverMC") == null) {
            log.warnT("ihomepages.mhp.host-missing", "未找到 SOYSHTTPOverMC 宿主插件，跳过自定义主页注册");
            return;
        }
        SoysHttpOverMcApi api = host.getApi();

        // 1) 逻辑配置（仅 enabled 开关）
        MainConfigReader cfgReader = new MainConfigReader(this);
        cfgReader.load();
        if (!cfgReader.isEnabled()) {
            homeApi = null;
            log.infoT("ihomepages.mhp.disabled",
                    "已在 config.yml 中禁用（enabled: false），跳过注册。");
            return;
        }

        // 2) 从本插件 config.yml 读取主页位置映射 homepage.pages（name -> 相对/绝对路径或 URL）
        HomepageState hpState = new HomepageState(this);
        org.bukkit.configuration.file.YamlConfiguration ihCfg = hpState.loadConfig();
        Map<String, String> specs = new LinkedHashMap<>();
        org.bukkit.configuration.ConfigurationSection pages = ihCfg.getConfigurationSection("homepage.pages");
        if (pages != null) {
            for (String key : pages.getKeys(false)) {
                String v = pages.getString(key);
                if (v != null && !v.trim().isEmpty()) specs.put(key, v.trim());
            }
        }
        if (!specs.containsKey("default")) {
            specs.put("default", HomepageEntryWriter.DEFAULT_SPEC);
        }
        String current = ihCfg.getString("homepage.current", "");
        if (current == null || current.isEmpty() || !specs.containsKey(current)) {
            current = "default";
        }

        // 3) 轻量登记表（仅记录位置，不持有字节）
        HomepageRegistry registry = new HomepageRegistry();
        for (Map.Entry<String, String> e : specs.entrySet()) {
            registry.register(e.getKey(), e.getValue());
        }
        // 恢复持久化的当前主页名，使 getCurrent()/命令查询在启动后即可用（此前缺失导致 list 不标当前、info 显示未设置）
        registry.setCurrentName(current);

        HomeApi apiFacade = new HomeApiImpl(host, registry, hpState);
        homeApi = apiFacade;

        // 3.0) 释放 dist / language / pages-dist 目录到本插件数据目录（供管理/自定义）
        // 注意：getDataFolder() 本身即插件数据目录（plugins/ihomepages），切勿再拼 "ihomepages"，否则会多套一层。
        migrateDefaultPage();
        extractResourceDir(this, "dist", new File(getDataFolder(), "dist"));
        extractResourceDir(this, "language", new File(getDataFolder(), "language"));
        // pages-dist/ = pages/ 下各 Vue3 主页工程的构建产物（如 landing/），随 jar 发布。
        // 只补齐缺失文件、不覆盖已存在副本，运营可直接改磁盘上的落地页做热替换。
        // config.yml 的 homepage.pages.<name> 用相对路径 "pages-dist/<name>/index.html"，
        // 由 HomepageEntryWriter 映射为 /web/plugins/ihomepages/pages-dist/<name>/index.html 入口跳转目标。
        extractResourceDir(this, "pages-dist", new File(getDataFolder(), "pages-dist"));

        // 3.0.1) 把本插件语言包注册为宿主 I18n 的额外语言源（合并进默认作用域：
        //        log.infoT / msgT / I18n.t 的 key 统一以 ihomepages. 为前缀，避免与宿主及其他插件键空间冲突）
        registerLanguageSource();

        // 3.1) 主页别名入口在 HomeExpansion 登记完成后应用（见 4.0 之后），
        //      避免与 dist 目录的 index.html 登记冲突。

        // 3.1.5) 网页动作基础层（actions.yml 配置驱动）：管理器/分类器/队列/去重存储/执行门面
        ActionConfigValidator actionValidator = new ActionConfigValidator();
        WebActionManager actionManager = new WebActionManager(this, actionValidator);
        actionManager.load();
        CommandClassifier classifier = new CommandClassifier();
        OfflineTaskQueue taskQueue = new OfflineTaskQueue(this);
        CommandRunner runner = new CommandRunner(this, classifier, taskQueue);
        ActionClaimStore claimStore = new ActionClaimStore();
        WebActionExecutor actionExecutor = new WebActionExecutor(this, actionManager, runner, taskQueue);

        // 3.1.6) 首页展示内容配置源：提前创建，HomeApiController 与 config reload 必须共用同一实例，
        //        否则热重载刷新的是另一个对象，HTTP 接口读到的仍是旧值。
        YamlHomeConfigSource home = new YamlHomeConfigSource(this);
        home.load();

        // 3.1.7) ERP「插件配置」热重载器：原地刷新 cfgReader / registry / web.home / homeSource。
        HomepagesConfigReloader configReloader = new HomepagesConfigReloader(
                registry, hpState, cfgReader, home);

        // 3.2) 注册 /soyshttp homepage 子指令（宿主 initCommand 之后再注入，命令方可生效）
        api.getExtension().registerSubCommand(
                new HomepageSubCommand(host, apiFacade, actionManager, taskQueue, configReloader));

        // 3.3) reload 钩子：宿主 /soyshttp reload 时按 homepage.current 重新应用 web.home（两种自动检测机制之一），
        //      并顺带热重载 actions.yml（服主改配置后随 /soyshttp reload 生效）
        api.registerReloadHook(() -> {
            actionManager.reload();
            String cur = hpState.readCurrent();
            if (cur == null || cur.isEmpty()) {
                cur = "default";
            }
            applyEntry(registry.getSpec(cur));
        });

        // 4) 接口（配置 JSON / 实时数据 / 网页动作）—— 与主页_switch 机制无关，保留
        //    home 已在 3.1.6 创建并加载（与 config reload 共用同一实例）
        IHomeConfigExporter exporter = new JsonHomeConfigExporter();
        HomeApiController controller = new HomeApiController(
                home, exporter, actionManager, actionExecutor, taskQueue, claimStore, this);

        // 4.0) SoysExpansion 改造（双 Expansion 方案 P）：
        //   HomeExpansion —— 主页实例：托管 dist/ 到 /web/plugins/ihomepages/（挂根），
        //     收编 HomeApiController 端点到 /api/plugins/ihomepages/...（替代原 registerController）。
        //   ErpExpansion —— ERP 实例（McerpExpansion 子类）：ERP API/数据自包含，
        //     前端资源根待指定（erpResourceRoot 占位），页面将来挂 /erp/ 子路径。
        //   web.home 同步保留（下方 3.1 段已应用）：首页入口不变。
        HomeExpansion homeExpansion = new HomeExpansion(controller);
        if (!homeExpansion.register()) {
            log.warnT("ihomepages.mhp.expansion-home-fail", "主页 Expansion 注册失败（identifier 冲突或数据层初始化失败）");
        }

        // 4.0.1) 应用主页别名入口：把 current 对应页面直出到 /web/plugins/ihomepages/index.html，
        //        根路径 / 指向 dist/_root.html。必须在 Expansion 登记之后，force 覆盖 index.html 才稳定。
        applyEntry(registry.getSpec(current));

        // ERP Expansion：控制器列表待 ERP 实现就位后传入；MCERP 未安装时
        // McerpExpansion 父类缺失 → NoClassDefFoundError，捕获后跳过（主页不受影响）。
        try {
            // ERP 主页管理 + 插件配置：构建服务与控制器，注入 ErpExpansion
            // （宿主按 owner 插件名补前缀 → /api/plugins/ihomepages/...，与 identifier 无关）
            IErpHomepageService erpHomepageSvc = new ErpHomepageServiceImpl(this);
            ErpHomepageController erpHomepageCtrl = new ErpHomepageController(erpHomepageSvc);
            IHomepagesConfigService erpConfigSvc = new HomepagesConfigServiceImpl(this, configReloader, home);
            ErpConfigController erpConfigCtrl = new ErpConfigController(erpConfigSvc);
            List<Object> erpControllers = new ArrayList<>();
            erpControllers.add(erpHomepageCtrl);
            erpControllers.add(erpConfigCtrl);
            ErpExpansion erpExpansion = new ErpExpansion(erpControllers);
            if (!erpExpansion.register()) {
                log.warnT("ihomepages.mhp.expansion-erp-fail", "ERP Expansion 注册失败");
            }
        } catch (NoClassDefFoundError e) {
            log.warnT("ihomepages.mhp.expansion-erp-skip", "MCERP 未安装，跳过 ERP Expansion: {0}", e.getMessage());
        }

        // 4.1) 动作离线任务补发：玩家上线时主线程自动补发
        Bukkit.getPluginManager().registerEvents(new ActionPendingListener(taskQueue), this);

        log.infoT("ihomepages.mhp.registered",
                "已注册自定义主页：主页位置 {0} 个（current={1}），API: /api/plugins/ihomepages/homepage/{config,live,action/list,action/execute,action/status}，网页动作 {2} 个",
                specs.size(), current, actionManager.all().size());
    }

    /**
     * 注册本插件语言包（zh_cn / en_us）为宿主 I18n 的额外语言源。
     * <p>合并进宿主默认作用域后，{@code log.infoT / msgT / I18n.t} 的 key 统一带
     * {@code ihomepages.} 前缀即可查表，未命中回退代码内模板。文件缺失（释放失败等）时跳过注册，不阻塞启动。</p>
     */
    private void registerLanguageSource() {
        if (langRegistered) {
            return;
        }
        File langDir = new File(getDataFolder(), "language");
        File zh = new File(langDir, "zh_cn.yml");
        File en = new File(langDir, "en_us.yml");
        if (zh.isFile()) {
            I18n.registerLanguageSource(null, "ihomepages", "自定义主页插件", "zh_cn", zh.getAbsolutePath());
        }
        if (en.isFile()) {
            I18n.registerLanguageSource(null, "ihomepages", "自定义主页插件", "en_us", en.getAbsolutePath());
        }
        langRegistered = true;
    }

    @Override
    public void onDisable() {
        homeApi = null;
        instance = null;
    }

    /**
     * 应用主页别名入口：把当前页内容写入 {@code dist/index.html}（插件根别名）与
     * {@code dist/_root.html}（根路径 web.home）。
     *
     * <p>不把手写内容登记为 {@code registerPage} 手动页：宿主对手动页按路径做 TTL 缓存，
     * 重新登记不会失效，热切换会持续返回旧内容。磁盘文件由目录条目惰性读盘，mtime 变化即失效。</p>
     */
    public static void applyEntry(String spec) {
        MyHomePages inst = instance;
        HttpOverMcPlugin host = HttpOverMcPlugin.getInstance();
        if (inst == null || host == null) {
            return;
        }
        HomepageEntryWriter.Result result = HomepageEntryWriter.apply(inst, spec);
        try {
            SoysHttpOverMcApi api = host.getApi();
            if (api != null && api.getWebPage() != null) {
                // 清理旧版本可能残留的手动别名（按专用 tag，不影响 dist/pages-dist 目录登记）
                api.getWebPage().unregisterByTag(HomepageEntryWriter.ALIAS_TAG);
            }
        } catch (Throwable t) {
            log.warnT("ihomepages.mhp.alias-clean-fail", "清理旧主页别名失败: {0}", t.getMessage());
        }
        String value = result.rootFile.getAbsolutePath();
        host.getDelegate().setWebHome(value);
        host.getWebFrontend().setHomeSpec(value);
        log.infoT("ihomepages.mhp.apply-entry", "已切换主页入口: {0} -> {1} (direct={2})", spec, value, result.direct);
    }

    /**
     * 旧版 {@code dist/index.html}（可编辑默认页）迁移为 {@code dist/default.html}，
     * 因为 {@code index.html} 现在由 {@link HomepageEntryWriter} 每次启动覆写为入口跳转页。
     */
    private void migrateDefaultPage() {
        File dist = new File(getDataFolder(), "dist");
        File idx = new File(dist, "index.html");
        File def = new File(dist, "default.html");
        if (def.isFile() || !idx.isFile() || HomepageEntryWriter.isEntryPage(idx)) {
            return;
        }
        try {
            Files.copy(idx.toPath(), def.toPath(), StandardCopyOption.REPLACE_EXISTING);
            log.infoT("ihomepages.mhp.migrate-default",
                    "已将旧 dist/index.html 迁移为默认页 dist/default.html");
        } catch (IOException e) {
            log.warnT("ihomepages.mhp.migrate-default-fail", "迁移默认页失败: {0}", e.getMessage());
        }
    }

    /** 从插件 jar 资源读取字节（用于伺服 dist/index.html）。 */
    public static byte[] readResource(JavaPlugin plugin, String path) {
        String res = path.startsWith("/") ? path.substring(1) : path;
        try (InputStream in = plugin.getClass().getClassLoader().getResourceAsStream(res)) {
            if (in == null) {
                return new byte[0];
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) {
                out.write(b, 0, n);
            }
            return out.toByteArray();
        } catch (IOException e) {
            return new byte[0];
        }
    }

    /**
     * 把 jar 内某个资源目录（含子目录）整棵释放到磁盘目标目录。
     * <p>仅补齐<b>缺失</b>的文件（不覆盖已存在的用户自定义副本），使插件更新能补新文件、同时保留运营修改。</p>
     *
     * @param plugin   本插件实例（取其 jar 位置）
     * @param resDir   jar 内资源目录，如 {@code dist}
     * @param outDir   磁盘目标目录
     */
    private static void extractResourceDir(JavaPlugin plugin, String resDir, File outDir) {
        File jar = null;
        try {
            URI loc = plugin.getClass().getProtectionDomain().getCodeSource().getLocation().toURI();
            jar = new File(loc);
        } catch (Exception e) {
            jar = null;
        }
        if (jar == null || !jar.isFile()) {
            log.warnT("ihomepages.log.homepage.extract-jar-missing",
                    "无法定位插件 jar，跳过 {0} 目录释放", resDir);
            return;
        }
        String prefix = resDir.endsWith("/") ? resDir : resDir + "/";
        try (JarFile jf = new JarFile(jar)) {
            Enumeration<JarEntry> en = jf.entries();
            while (en.hasMoreElements()) {
                JarEntry e = en.nextElement();
                String name = e.getName();
                if (e.isDirectory() || !name.startsWith(prefix)) {
                    continue;
                }
                String rel = name.substring(prefix.length());
                if (rel.isEmpty()) {
                    continue;
                }
                File out = new File(outDir, rel);
                if (out.exists()) {
                    continue; // 已存在则跳过，保留用户自定义
                }
                out.getParentFile().mkdirs();
                try (InputStream in = jf.getInputStream(e)) {
                    Files.copy(in, out.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            }
            log.infoT("ihomepages.log.homepage.extracted",
                    "已释放目录 {0} → {1}", resDir, outDir.getAbsolutePath());
        } catch (IOException ex) {
            log.warnT("ihomepages.log.homepage.extract-fail",
                    "释放目录 {0} 失败: {1}", resDir, ex.getMessage());
        }
    }

    /** 从磁盘文件读取全部字节（优先于 jar 资源，便于运营自定义已释放的首页）。 */
    private static byte[] readFile(File file) {
        if (file == null || !file.isFile()) {
            return new byte[0];
        }
        try {
            return Files.readAllBytes(file.toPath());
        } catch (IOException e) {
            return new byte[0];
        }
    }
}