package io.github.stone.sesame.ui.nativeui;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import io.github.stone.sesame.util.Log;

/**
 * 「关于软件」文案（v21162 重写：只保留 免责声明 / 开源致谢 / 使用说明；
 * 使用说明整篇放 assets/manual.md，先沿用 GR 的再慢慢改）。
 */
public final class AboutContent {

    private AboutContent() {
    }

    /** 当前免责声明日期；日期变了，首次启动的「使用前请阅读」会重新弹出 */
    public static final String TERMS_DATE = "2026-12-24";

    public static final String DISCLAIMER = "芝麻粒-ST 免责声明\n"
            + "2026-12-24\n"
            + "\n"
            + "一、性质\n"
            + "芝麻粒-ST 是个人出于学习和技术交流目的开发、免费公开源代码的项目。它与支付宝、蚂蚁集团、钉钉及其关联公司没有任何隶属、合作或授权关系，也不代表这些公司的立场。文中出现的产品名称、图标仅用于说明用途，权利归各自所有人。\n"
            + "\n"
            + "二、使用后果\n"
            + "本项目需要借助 LSPosed 等框架运行在支付宝、钉钉进程里，替用户执行原本要手动完成的动作。这样做可能不符合平台使用规则，可能带来账号功能受限、权益被收回、账号被临时或永久限制甚至封禁等后果。是否使用、是否开启某功能由你自行决定，后果由你承担；作者无法干预平台的处理，也无法承诺恢复账号或权益。平台或系统升级后，功能也可能失效或出现异常。\n"
            + "\n"
            + "三、数据与联网\n"
            + "作者没有服务器，不收集、不保存、不上传你的账号信息、好友、能量、任务记录等数据；配置、日志与统计只保存在你手机本地，可随时清除。模块注入后产生的网络请求，使用的是支付宝、钉钉客户端自身的网络权限，只用于完成你已开启的功能。只有你主动使用在线功能时（例如「测试 AI 答题」「打开链接」），项目才会直接联网；启用 AI 答题时，题目文字会发送给你自行填写的第三方 AI 服务，由你和该服务的约定处理，作者不参与、不代收。\n"
            + "\n"
            + "四、许可与责任\n"
            + "本项目按 GPL-3.0 许可开源，许可证全文见仓库的 LICENSE 文件；上游项目、参考项目与开源组件的致谢见仓库及 App 内「开源致谢」。在法律允许的范围内，作者不对因使用或无法使用本项目产生的损失承担责任（包括账号、权益、数据等方面的损失）。\n"
            + "\n"
            + "五、联系与处理\n"
            + "如果你认为项目中的名称、图片、文字或代码侵犯了你的权利，请通过邮箱 mystonest@126.com 联系，作者核实后会尽快修改或移除；如平台要求下架，也会配合处理。";

    public static final String CREDITS = "芝麻粒-ST 开源致谢\n"
            + "\n"
            + "一、上游与参考项目\n"
            + "· 上游：芝麻粒-GR（GR 2.0.4，Dragon813/Sesame-GR）\n"
            + "  本项目在其基础上移植重建，沿用 GPL-3.0 许可，保留原项目及作者的版权声明；原作者与贡献者见该仓库致谢。\n"
            + "· 主要借鉴：LoveKey（Loveskyfullmoon/Sesame-Lovesky）\n"
            + "  部分玩法、界面与实现思路参考自该项目。\n"
            + "· 其他参考：TK、M、Xu、F、Y。\n"
            + "\n"
            + "二、开源组件与许可证\n"
            + "· 本项目按 GPL-3.0 发布，许可证全文见仓库 LICENSE 文件。\n"
            + "· 使用的开源组件：Jackson（JSON）、XLog（日志）、NanoHTTPD（本机 HTTP 服务）、Android WebView（长文本展示）、Xposed / LSPosed（模块框架）；版权与许可归各自作者所有。";

    /** 使用说明（assets/manual.md，v21162 先照 GR 的，改了应用名） */
    public static String loadManual(Context context) {
        try (InputStream in = context.getAssets().open("manual.md")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return out.toString("UTF-8");
        } catch (Throwable t) {
            Log.printStackTrace("AboutContent", t);
            return "使用说明读取失败";
        }
    }
}
