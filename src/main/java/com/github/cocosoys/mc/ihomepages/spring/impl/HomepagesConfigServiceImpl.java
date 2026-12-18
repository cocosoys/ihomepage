package com.github.cocosoys.mc.ihomepages.spring.impl;

import com.github.cocosoys.mc.ihomepages.MyHomePages;
import com.github.cocosoys.mc.ihomepages.config.HomepagesConfigReloader;
import com.github.cocosoys.mc.ihomepages.config.IHomeConfigSource;
import com.github.cocosoys.mc.ihomepages.spring.entity.HomepagesConfigFile;
import com.github.cocosoys.mc.ihomepages.spring.entity.vo.HomepagesConfigFileVo;
import com.github.cocosoys.mc.ihomepages.spring.entity.vo.HomepagesConfigSaveVo;
import com.github.cocosoys.mc.ihomepages.spring.service.IHomepagesConfigService;
import com.github.cocosoys.mc.soyshttpovermc.platform.PlatformYaml;
import com.github.cocosoys.mc.soyshttpovermc.util.AjaxResult;
import com.github.cocosoys.mc.soyshttpovermc.util.ConfigUtil;
import org.bukkit.Bukkit;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * iHomePages 配置文件编辑实现：目标目录 = owner 插件（ihomepages）自己的数据目录。
 *
 * <p><b>自包含</b>：构造器注入 owner 实例，按 {@code plugin.getDataFolder()} 解析，
 * 不写死任何插件名、不依赖 Bukkit PluginManager 去查别的插件目录。这与参考实现
 * {@code SoysConfigServiceImpl}（网关 ERP 编辑 SOYSHTTPOverMC 的配置）不同。</p>
 *
 * <p>读写全部复用平台层：{@link PlatformYaml#load}/{@link PlatformYaml#save}
 * （统一接管编码，低版本 UTF-8 不乱码）+ {@link ConfigUtil#toMap}/{@link ConfigUtil#toYaml}
 * （YAML ↔ Map 递归转换）。全量写回，注释不保留。所有方法 try/catch(Throwable)，
 * 把异常转成 {@code AjaxResult.error(msg)}，不让堆栈穿透到 HTTP。</p>
 */
public class HomepagesConfigServiceImpl implements IHomepagesConfigService {

    private final MyHomePages plugin;
    private final HomepagesConfigReloader reloader;
    private final IHomeConfigSource homeSource;

    public HomepagesConfigServiceImpl(MyHomePages plugin, HomepagesConfigReloader reloader,
                                      IHomeConfigSource homeSource) {
        this.plugin = plugin;
        this.reloader = reloader;
        this.homeSource = homeSource;
    }

    @Override
    public AjaxResult list() {
        try {
            List<HomepagesConfigFileVo> rows = new ArrayList<>();
            for (HomepagesConfigFile f : HomepagesConfigFile.values()) {
                HomepagesConfigFileVo vo = new HomepagesConfigFileVo();
                vo.setId(f.getId());
                vo.setName(f.getName());
                vo.setFile(f.getFile());
                vo.setDesc(f.getDesc());
                rows.add(vo);
            }
            return AjaxResult.success(rows);
        } catch (Throwable t) {
            return AjaxResult.error("配置清单查询失败：" + t.getMessage());
        }
    }

    @Override
    public AjaxResult load(String fileId) {
        try {
            HomepagesConfigFile f = requireFile(fileId);
            File file = resolve(f);
            if (!file.isFile()) {
                return AjaxResult.error("配置文件不存在，请先启动一次插件生成默认配置: "
                        + file.getPath());
            }
            return AjaxResult.success(ConfigUtil.toMap(PlatformYaml.load(file)));
        } catch (Throwable t) {
            return AjaxResult.error("配置读取失败：" + t.getMessage());
        }
    }

    @Override
    public AjaxResult save(String fileId, Map<String, Object> data) {
        try {
            HomepagesConfigFile f = requireFile(fileId);
            File file = resolve(f);
            if (!file.isFile()) {
                return AjaxResult.error("配置文件不存在，请先启动一次插件生成默认配置: "
                        + file.getPath());
            }
            if (data == null) {
                return AjaxResult.error("配置内容为空");
            }
            PlatformYaml.save(ConfigUtil.toYaml(data), file);
            // “保存并热重载”：保存成功后自动触发运行期热重载，无需再手敲命令
            scheduleHotReload(f);
            return AjaxResult.success(HomepagesConfigSaveVo.of(f.getFile(),
                    "已保存并触发热重载（enabled 开关、新增/删除主页映射需重启服务器）"));
        } catch (Throwable t) {
            return AjaxResult.error("配置保存失败：" + t.getMessage());
        }
    }

    // ===== 内部 =====

    /**
     * 保存后自动热重载：config.yml → 完整重读（registry/web.home/别名入口）；
     * home.yml → 仅刷新首页展示内容。HTTP 线程写盘，重载切回主线程执行。
     */
    private void scheduleHotReload(HomepagesConfigFile f) {
        Runnable task = () -> {
            try {
                if (f == HomepagesConfigFile.HOME) {
                    if (homeSource != null) {
                        homeSource.refresh();
                    }
                } else if (reloader != null) {
                    reloader.reload();
                }
            } catch (Throwable t) {
                if (plugin != null) {
                    plugin.getLogger().warning("[iHomePage] 保存后热重载失败: " + t.getMessage());
                }
            }
        };
        try {
            if (Bukkit.isPrimaryThread()) {
                task.run();
            } else {
                Bukkit.getScheduler().runTask(plugin, task);
            }
        } catch (Throwable t) {
            if (plugin != null) {
                plugin.getLogger().warning("[iHomePage] 调度热重载失败: " + t.getMessage());
            }
        }
    }

    private static HomepagesConfigFile requireFile(String fileId) {
        HomepagesConfigFile f = HomepagesConfigFile.byId(fileId);
        if (f == null) {
            throw new IllegalArgumentException("未知配置文件 id: " + fileId);
        }
        return f;
    }

    /** owner 插件自己的数据目录下解析目标文件。 */
    private File resolve(HomepagesConfigFile f) {
        if (plugin == null) {
            throw new IllegalStateException("owner 插件实例未注入");
        }
        return new File(plugin.getDataFolder(), f.getFile());
    }
}
