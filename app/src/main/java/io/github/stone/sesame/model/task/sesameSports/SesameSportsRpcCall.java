package io.github.stone.sesame.model.task.sesameSports;

import io.github.stone.sesame.hook.MtopSender;
import io.github.stone.sesame.hook.SesameDogAuth;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.StringUtil;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 体育游乐记(alisports「dog」活动, appId=2018073060792690) MTOP 接口封装。
 *
 * <p>参数模板全部对齐真机抓包(见 temp/.sports 报告):
 * <ul>
 *   <li>接口前缀是 {@code mtop.alisports.play.dog.common.*}(上一轮芝麻粒游乐记是
 *       {@code mtop.alisports.play.sesamedog.*}, 两者不同, 但授权方式一致);</li>
 *   <li>请求头必须带 {@code alty_ext=version=2} 与 {@code alty_sso_token=<sso token>};</li>
 *   <li>{@code forward} / {@code refreshPoints} 需要 {@code needWua=true}(wua/asac 由宿主安全 SDK 生成);</li>
 *   <li>抓包实测这些接口的 data 里**没有** accessToken 字段, 鉴权只靠请求头——不要照搬芝麻狗;</li>
 *   <li>接口版本统一 1.0(授权类接口 2.0)。</li>
 * </ul>
 */
public class SesameSportsRpcCall {

    private SesameSportsRpcCall() {
    }

    private static final String TAG = "SesameSportsRpcCall";
    private static final String VERSION = "1.0";

    /** 抓包实测渠道号(请求 extendData.chn)。 */
    public static final String CHN = "alipay.zfbsy.gg";
    /** 抓包实测活动任务中心 id(getTaskModuleInfo 参数)。 */
    public static final String TASK_ACTIVITY_ID = "13278";

    public static final String API_PAGEROUTE = "mtop.alisports.play.common.pageroute";
    public static final String API_PLAY_STATE = "mtop.alisports.play.dog.common.obtainPlayState";
    public static final String API_INDEX = "mtop.alisports.play.dog.common.index";
    public static final String API_FORWARD = "mtop.alisports.play.dog.common.forward";
    public static final String API_REFRESH_POINTS = "mtop.alisports.play.dog.common.refreshPoints";
    /** 每日签到领体力(2026-12-13 抓包: 活动页「签到领体力」按钮)。 */
    public static final String API_SIGN = "mtop.alisports.play.dog.common.sign";
    /** 连签组件-查签到位(2026-12-13 02:27 抓包: 请求 {"activityId":"215"})。 */
    public static final String API_SIGN_PITS = "mtop.alisports.messi.sign.getUserSignPits";
    /** 连签组件-执行签到(2026-12-13 02:27 抓包: 请求 {"activityId":215,"periodId":416})。 */
    public static final String API_SIGN_DO = "mtop.alisports.messi.sign.sign";
    /** 乐游记自己的连签活动 id(来自 dog.common.index 的 extraData.signActivityId)。 */
    public static final String SIGN_ACTIVITY_DOG = "215";
    public static final String API_LIST_RECORD = "mtop.alisports.play.dog.common.listplayingrecord";
    public static final String API_CHANGE_RECORD = "mtop.alisports.play.dog.common.changeplayingrecord";
    public static final String API_QUERY_AWARD = "mtop.alisports.play.dog.common.queryAward";
    public static final String API_CHOOSE_AWARD = "mtop.alisports.play.dog.common.chooseAwardPlay";
    public static final String API_TASK_MODULE = "mtop.alisports.messi.taskcenter.getTaskModuleInfo";
    /** 任务开始上报: 浏览类任务先报 preDone, 停留够 browseTime 后再报 done。 */
    public static final String API_TASK_PRE_DONE = "mtop.alisports.messi.taskcenter.preDone";
    /** 任务完成上报: 请求体只有 taskId(与旧版乐游记 completePopup 一致)。 */
    public static final String API_TASK_DONE = "mtop.alisports.activity.taskcenter.done";
    /** 任务完成上报(与 preDone 同前缀, 2026-12-13 抓包后新增的候选)。 */
    public static final String API_TASK_DONE_MESSI = "mtop.alisports.messi.taskcenter.done";
    /**
     * 打开任务详情(2026-12-13 抓包: 宿主点任务卡时由页面自己发, 带 dis-point 归因)。
     *
     * <p>这是「去完成」真实链路里宿主唯一会发、而模块当前没发的调用: 宿主点任务卡后不发 done,
     * 只发这一条 {@code queryUserTaskDetail}, 服务端据此记「用户确实打开了这条任务」。外部页类
     * (BROWSE_EXTERNAL_PAGE / LINK_CLICK / MINI_APP_INDEX_VISIT) 静默完成失败, 很可能就是因为
     * 少了这一条页面级访问上报。
     */
    public static final String API_TASK_DETAIL = "mtop.alisports.messi.taskcenter.queryUserTaskDetail";
    /** 点商品上报: 购物车点商品类任务逐件上报, 2026-12-13 06:24 抓包实录。 */
    public static final String API_ITEM_CLICK = "mtop.alisports.messi.taskcenter.itemclick";
    /** 「从支付宝首页回来」任务完成上报: 2026-12-13 host 抓包实录, 静默调用即计数。 */
    public static final String API_MINI_APP_INDEX_VISIT = "mtop.alisports.activity.quest.quest.miniAppIndexVisit";
    /**
     * 购物车点商品类任务(ITEM_CLICK_TASK)的商品列表接口。
     *
     * <p>2026-12-13 06:23 抓包: 宿主点「看看购物车商品」后, 页面调
     * {@code mtop.alisports.club.goodsad.getAds}(moduleId=505) 拿购物车商品,
     * 响应 goodsAdItems[].strItemId 就是随后 itemclick 要用的 itemId(加密串)。
     */
    public static final String API_GOODS_AD = "mtop.alisports.club.goodsad.getAds";
    /** 购物车商品点击埋点: itemclick 生效的前置, 2026-12-14 抓包定论。 */
    public static final String API_GOODS_AD_CLICK = "mtop.alisports.club.goodsad.report.click";

    /**
     * 任务奖励(体力/卡币)领取接口。
     *
     * <p>2026-10-21 真机抓包实测(shared_log_1792518327707, 点活动页「领取」那一刻):
     * <ul>
     *   <li>接口名 {@code mtop.alisports.messi.taskcenter.grant};</li>
     *   <li>请求体只有 {@code {"taskId":"37477"}} —— 没有 taskActivityId, 也没有 pitId;</li>
     *   <li>{@code needWua=true}; ret={@code SUCCESS::调用成功};</li>
     *   <li>返回 {@code data.grantResult.pointNum / kabiNum}(例: 300 体力 + 2 卡币; 连续任务按档发,
     *       单档 300/500/… 与任务卡上显示的 subAddInfo 总和不是一个数);</li>
     *   <li>领奖后任务中心该任务 status 由 {@code 1}(已完成待领取) 变为 {@code 2}(已领取),
     *       receiveCount=1、leftReceiveCount=0。</li>
     * </ul>
     */
    public static final String API_CLAIM_TASK = "mtop.alisports.messi.taskcenter.grant";

    // ── 天天开蚌(CLAM_PLAY) / 天天挖矿(MINING_PLAY) ─────────────────────────
    // 2026-12-13 抓包: 两个玩法都是纯服务端会话式接口, 请求体极简, 没有曝光埋点依赖。
    // 开蚌: sign → autoopen; 挖矿: index → sign → realtimeinfo(收矿)。
    public static final String API_CLAM_INDEX = "mtop.alisports.play.clam.indexinfo";
    public static final String API_CLAM_SIGN_INFO = "mtop.alisports.play.clam.signInfo";
    public static final String API_CLAM_SIGN = "mtop.alisports.play.clam.sign";
    public static final String API_CLAM_OPEN = "mtop.alisports.play.clam.autoopen";
    public static final String API_MINING_INDEX = "mtop.alisports.play.mining.index";
    public static final String API_MINING_SIGN_INFO = "mtop.alisports.play.mining.signInfo";
    public static final String API_MINING_SIGN = "mtop.alisports.play.mining.sign";
    public static final String API_MINING_REALTIME = "mtop.alisports.play.mining.realtimeinfo";

    /** 周周刮刮乐(活动页左侧入口)。2026-12-18 宿主真机 trace 抓到请求体 {"bizCode":"DOG"}。 */
    public static final String API_SCRATCH_INDEX = "mtop.alisports.play.scratch.index";

    public static MtopSender.Result scratchIndex() {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject data = new JSONObject();
                    data.put("bizCode", "DOG");
                    return MtopSender.send(API_SCRATCH_INDEX, VERSION, data.toString(), false, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "scratch call err:" + API_SCRATCH_INDEX, t);
                    return null;
                }
            }
        });
    }

    /** 开蚌类接口通用请求体: 只有渠道。 */
    private static MtopSender.Result chnCall(final String api) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject data = new JSONObject();
                    data.put("chn", CHN);
                    return MtopSender.send(api, VERSION, data.toString(), false, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "clam call err:" + api, t);
                    return null;
                }
            }
        });
    }

    /** 挖矿类接口通用请求体: 空对象。 */
    private static MtopSender.Result emptyCall(final String api) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    return MtopSender.send(api, VERSION, "{}", false, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "mining call err:" + api, t);
                    return null;
                }
            }
        });
    }

    public static MtopSender.Result clamIndex() {
        return chnCall(API_CLAM_INDEX);
    }

    public static MtopSender.Result clamSignInfo() {
        return chnCall(API_CLAM_SIGN_INFO);
    }

    public static MtopSender.Result clamSign() {
        return chnCall(API_CLAM_SIGN);
    }

    public static MtopSender.Result clamAutoOpen() {
        return chnCall(API_CLAM_OPEN);
    }

    public static MtopSender.Result miningIndex() {
        return emptyCall(API_MINING_INDEX);
    }

    public static MtopSender.Result miningSignInfo() {
        return emptyCall(API_MINING_SIGN_INFO);
    }

    public static MtopSender.Result miningSign() {
        return emptyCall(API_MINING_SIGN);
    }

    public static MtopSender.Result miningRealtime() {
        return emptyCall(API_MINING_REALTIME);
    }

    /** 需要 token 的调用。 */
    public interface TokenCall {
        MtopSender.Result run(String token);
    }

    // ═══════════════════════════ 链路接口 ═══════════════════════════

    /** 进入活动页(判定 routeRedirectType, 兼作活动可用性探测)。 */
    public static MtopSender.Result pageroute() {
        try {
            JSONObject extra = new JSONObject();
            extra.put("chn", CHN);
            extra.put("version", VERSION);
            extra.put("entranceFlag", true);
            JSONObject data = new JSONObject();
            data.put("extraData", extra.toString());
            // 抓包里 pageroute 也带 alty_ext/alty_sso_token; 拿不到 token 也不阻断(该接口本身不校验)
            String token = SesameDogAuth.peekToken();
            return MtopSender.send(API_PAGEROUTE, VERSION, data.toString(), false,
                    StringUtil.isEmpty(token) ? null : authHeaders(token));
        } catch (Throwable t) {
            Log.err(TAG, "pageroute err:", t);
            return null;
        }
    }

    /**
     * 活动状态: 返回 PLAYING 才能前进(体育游乐记特有前置)。
     * 抓包: data 直接是字符串 {@code "PLAYING"}。
     */
    public static MtopSender.Result playState() {
        try {
            JSONObject data = new JSONObject();
            String token = SesameDogAuth.peekToken();
            return MtopSender.send(API_PLAY_STATE, VERSION, data.toString(), false,
                    StringUtil.isEmpty(token) ? null : authHeaders(token));
        } catch (Throwable t) {
            Log.err(TAG, "playState err:", t);
            return null;
        }
    }

    /** 活动首页: 当前城市/记录/节点状态, 体力余额(points)与单次消耗(singleConsumePoints)。 */
    public static MtopSender.Result index() {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject extend = new JSONObject();
                    extend.put("exposureNum", 0);
                    extend.put("chn", CHN);
                    extend.put("dogVersion", "3.0");
                    JSONObject data = new JSONObject();
                    data.put("extendData", extend.toString());
                    return MtopSender.send(API_INDEX, VERSION, data.toString(), false, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "index err:", t);
                    return null;
                }
            }
        });
    }

    /**
     * 刷新/结算体力(抓包实测的「领体力」入口: 活动页点体力条会打这个接口)。
     * needWua=true; 返回 {@code points}(结算后余额) 与 {@code singleConsumePoints}。
     */
    public static MtopSender.Result refreshPoints() {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    return MtopSender.send(API_REFRESH_POINTS, VERSION, "{}", true, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "refreshPoints err:", t);
                    return null;
                }
            }
        });
    }

    /**
     * 每日签到领体力(2026-12-13 真机抓包实测: 活动页「签到领体力」按钮打的就是这个接口)。
     *
     * <p>请求体固定 {@code {"extendData":"{\"chn\":\"\"}"}}; 体质 800 → 10800(+10000 基础),
     * 次日还有「每多前进1次 +400」的叠加奖励。一天只能签一次, 重复调用由服务端兜住。
     */
    public static MtopSender.Result sign() {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    return MtopSender.send(API_SIGN, VERSION, "{\"extendData\":\"{\\\"chn\\\":\\\"\\\"}\"}",
                            false, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "sign err:", t);
                    return null;
                }
            }
        });
    }

    /** 查连签位信息(activityId 用字符串, 与宿主一致)。 */
    public static MtopSender.Result signPits(final String activityId) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject data = new JSONObject();
                    data.put("activityId", activityId);
                    return MtopSender.send(API_SIGN_PITS, VERSION, data.toString(), false, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "signPits err:", t);
                    return null;
                }
            }
        });
    }

    /**
     * 执行连签(activityId / periodId 都是数字, 与宿主一致)。
     *
     * <p>2026-12-13 实测: 乐游记 activityId=215 periodId=416 → +300;
     * 同组件还有 227(+1)、230(+20) 等别的活动, 各自 periodId 不同, 必须先从
     * {@link #signPits(String)} 拿到再签。
     */
    public static MtopSender.Result doSign(final int activityId, final int periodId) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject data = new JSONObject();
                    data.put("activityId", activityId);
                    data.put("periodId", periodId);
                    return MtopSender.send(API_SIGN_DO, VERSION, data.toString(), false, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "doSign err:", t);
                    return null;
                }
            }
        });
    }

    /** 前进一次(消耗 singleConsumePoints 体力, 涨站点进度)。 */
    public static MtopSender.Result forward(final String playingKey) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject extend = new JSONObject();
                    extend.put("chn", CHN);
                    extend.put("dogVersion", "3.1");
                    extend.put("exposureNum", JSONObject.NULL);
                    JSONObject data = new JSONObject();
                    data.put("extendData", extend.toString());
                    data.put("playingKey", playingKey == null ? "" : playingKey);
                    return MtopSender.send(API_FORWARD, VERSION, data.toString(), true, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "forward err:", t);
                    return null;
                }
            }
        });
    }

    /** 我参与过的城市游玩记录(含 progress / usedPoints / siteConfig)。 */
    public static MtopSender.Result listRecords() {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    return MtopSender.send(API_LIST_RECORD, VERSION, "{}", false, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "listRecords err:", t);
                    return null;
                }
            }
        });
    }

    /** 切换当前游玩记录(城市), 参数名是 playingRecordId(抓包为数值型)。 */
    public static MtopSender.Result changeRecord(final String playingRecordId) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject data = new JSONObject();
                    data.put("playingRecordId", recordIdValue(playingRecordId));
                    return MtopSender.send(API_CHANGE_RECORD, VERSION, data.toString(), false, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "changeRecord err:", t);
                    return null;
                }
            }
        });
    }

    /** 可领奖城市列表(切换城市前的选奖页)。 */
    public static MtopSender.Result queryAward() {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject extend = new JSONObject();
                    extend.put("channelSource", "multiPlaying");
                    JSONObject data = new JSONObject();
                    data.put("extendData", extend.toString());
                    data.put("pageSize", 20);
                    return MtopSender.send(API_QUERY_AWARD, VERSION, data.toString(), false, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "queryAward err:", t);
                    return null;
                }
            }
        });
    }

    /** 选定某城市的奖励(切城市流程里的最后一步)。 */
    public static MtopSender.Result chooseAwardPlay(final String awardKey) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject extend = new JSONObject();
                    extend.put("chn", CHN);
                    JSONObject data = new JSONObject();
                    data.put("awardKey", awardKey == null ? "" : awardKey);
                    data.put("extendData", extend.toString());
                    return MtopSender.send(API_CHOOSE_AWARD, VERSION, data.toString(), false, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "chooseAwardPlay err:", t);
                    return null;
                }
            }
        });
    }

    /** 活动任务中心: 任务清单与完成/领取状态(奖励体力 DOG_POINT)。 */
    public static MtopSender.Result taskModuleInfo() {
        return taskModuleInfo(TASK_ACTIVITY_ID);
    }

    public static MtopSender.Result taskModuleInfo(final String activityId) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject data = new JSONObject();
                    data.put("taskActivityId", activityId == null ? "" : activityId);
                    return MtopSender.send(API_TASK_MODULE, VERSION, data.toString(), false, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "taskModuleInfo err:", t);
                    return null;
                }
            }
        });
    }

    /**
     * 带 backwardTaskId 拉任务中心(宿主「去完成」的第二步, 2026-12-13 01:46 抓包实录):
     * {@code {"extendParams":"{\"backwardTaskId\":\"37227\",\"lbsAuthStatus\":0}","taskActivityId":"13278"}}。
     *
     * <p>这是任务归因标记: 服务端靠它把接下来发生的页面曝光(dis-point)算到这条任务头上。
     * 少了这一步, 即使页面真被打开也不会计数 —— 这是纯 API 补 extendParams 仍然 0 命中的原因。
     */
    public static MtopSender.Result taskModuleInfoBackward(final String taskId) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject ep = new JSONObject();
                    ep.put("backwardTaskId", taskId == null ? "" : taskId);
                    ep.put("lbsAuthStatus", 0);
                    JSONObject data = new JSONObject();
                    data.put("extendParams", ep.toString());
                    data.put("taskActivityId", TASK_ACTIVITY_ID);
                    return MtopSender.send(API_TASK_MODULE, VERSION, data.toString(), true, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "taskModuleInfoBackward err:", t);
                    return null;
                }
            }
        });
    }

    /**
     * 宿主「去完成」时的 extendParams(2026-12-13 01:26 抓包实录)。
     *
     * <p>宿主真实请求: {@code {"extendParams":"{\"chn\":\"alipay.zfbsy.gg\",\"dis-point\":\"a21bke.alipay_zfbsy_gg.0.0\"}","taskId":"38099"}}。
     * 我们之前只发 {@code {"taskId":"38099"}}, 少了 extendParams —— 这是 preDone 能不能被服务端认账的关键:
     * 服务端靠 {@code dis-point} 这条支付宝页面埋点来判断「用户确实从任务中心进了页面并停留」。
     */
    public static String taskExtendParams() {
        try {
            JSONObject ep = new JSONObject();
            ep.put("chn", CHN);
            ep.put("dis-point", "a21bke.alipay_zfbsy_gg.0.0");
            return ep.toString();
        } catch (Throwable t) {
            return "{\"chn\":\"" + CHN + "\",\"dis-point\":\"a21bke.alipay_zfbsy_gg.0.0\"}";
        }
    }

    /** 上报「开始做任务」(带宿主同款 extendParams)。 */
    public static MtopSender.Result preDoneTask(final String taskId) {
        return preDoneTask(taskId, taskExtendParams());
    }

    /** 上报「开始做任务」, extendParams 为 JSON 字符串(为 null 时不带)。 */
    public static MtopSender.Result preDoneTask(final String taskId, final String extendParams) {
        return taskStateCall(API_TASK_PRE_DONE, taskId, extendParams);
    }

    /**
     * 上报「任务完成」。
     *
     * <p>2026-12-13 抓包复盘: preDone 走 {@code messi.taskcenter} 前缀一律 SUCCESS, 而 done 走
     * {@code activity.taskcenter} 前缀一律 {@code NOT_SUPPORT_CURRENT_REQUEST}——差的很可能就是前缀。
     * 所以这里先按 preDone 用同一个 {@code messi.taskcenter.done}, 不行再回退到老前缀。
     */
    public static MtopSender.Result doneTask(final String taskId) {
        MtopSender.Result r = taskStateCall(API_TASK_DONE_MESSI, taskId);
        if (r != null && r.ok) {
            return r;
        }
        MtopSender.Result legacy = taskStateCall(API_TASK_DONE, taskId);
        if (legacy != null && legacy.ok) {
            return legacy;
        }
        return r != null ? r : legacy;
    }

    private static MtopSender.Result taskStateCall(final String api, final String taskId) {
        return taskStateCall(api, taskId, null);
    }

    private static MtopSender.Result taskStateCall(final String api, final String taskId,
                                                   final String extendParams) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject data = new JSONObject();
                    data.put("taskId", taskId == null ? "" : taskId);
                    if (!StringUtil.isEmpty(extendParams)) {
                        data.put("extendParams", extendParams);
                    }
                    return MtopSender.send(api, VERSION, data.toString(), true, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "taskStateCall err: " + api, t);
                    return null;
                }
            }
        });
    }

    /**
     * 按宿主真实姿势上报「任务完成」(2026-12-13 06:23:51 抓包实录, 直接 SUCCESS)。
     *
     * <p>宿主请求: {@code {"extendParams":"{\"chn\":\"alipay.zfbsy.gg\",
     * \"dis-point\":\"a21i0.28763914.tasklist.34080\"}","taskId":34080}}。
     * 关键就是 {@code dis-point} 必须是 {@code a21i0.28763914.tasklist.<taskId>},
     * 且 {@code taskId} 是数字不是字符串 —— 之前只传 taskId、或沿用 preDone 的
     * {@code a21bke.alipay_zfbsy_gg.0.0}, 都会被服务端判 NOT_SUPPORT_CURRENT_REQUEST。
     */
    public static MtopSender.Result doneTaskWithSpm(final String taskId) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject ep = new JSONObject();
                    ep.put("chn", CHN);
                    ep.put("dis-point", "a21i0.28763914.tasklist." + taskId);
                    JSONObject data = new JSONObject();
                    data.put("extendParams", ep.toString());
                    data.put("taskId", Long.parseLong(taskId.trim()));
                    return MtopSender.send(API_TASK_DONE, VERSION, data.toString(), true, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "doneTaskWithSpm err:", t);
                    return null;
                }
            }
        });
    }

    /**
     * 静默打开任务详情(照抄宿主点任务卡时页面自己发的那条 queryUserTaskDetail)。
     *
     * <p>请求体与抓包一致: taskId 是字符串, extendParams.dis-point 用
     * {@code a21i0.28763914.tasklist.<taskId>} 做归因。
     */
    public static MtopSender.Result queryUserTaskDetail(final String taskId) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject ep = new JSONObject();
                    ep.put("chn", CHN);
                    ep.put("dis-point", "a21i0.28763914.tasklist." + (taskId == null ? "" : taskId));
                    JSONObject data = new JSONObject();
                    data.put("extendParams", ep.toString());
                    data.put("taskId", taskId == null ? "" : taskId);
                    return MtopSender.send(API_TASK_DETAIL, VERSION, data.toString(), true, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "queryUserTaskDetail err:", t);
                    return null;
                }
            }
        });
    }

    /**
     * 「从支付宝首页回来」任务静默完成(2026-12-13 host 抓包实录)。
     *
     * <p>请求体: {@code {"extendParams":"{\"fromChannel\":\"alipay.zfbsy.gg\"}"}};
     * ret=SUCCESS。服务端直接据此计数, 不需要真做「活动页→首页→活动页」三段往返。
     */
    public static MtopSender.Result miniAppIndexVisit() {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject ep = new JSONObject();
                    ep.put("fromChannel", CHN);
                    JSONObject data = new JSONObject();
                    data.put("extendParams", ep.toString());
                    return MtopSender.send(API_MINI_APP_INDEX_VISIT, VERSION, data.toString(), true, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "miniAppIndexVisit err:", t);
                    return null;
                }
            }
        });
    }

    /**
     * 重放 mmstat EXP 曝光埋点(wgo.mmstat.com, 明文无签名)。
     *
     * <p>2026-12-13 抓包实证: done 放行的任务(34080/37059)都在 mmstat EXP 曝光列表里,
     * 被 NOT_SUPPORT 拒绝的 17 个任务全都不在 —— 页面曝光是 done 放行的前置。此前
     * 手工发 {@code alisports.game.browse-play} 不认, 是因为发错了埋点类型; 真正的
     * 任务是 {@code gmkey=EXP + spm-url=a21i0.28763914.tasklist.<taskId>}。
     *
     * <p>aplus 的 wgo 埋点走 {@code java.net.URL#openConnection()}(见 HttpTraceHook 注释),
     * 不是 mtop 签名通道, 所以从支付宝进程内直接 HttpURLConnection POST 即可重放。
     *
     * @return 是否成功发出(HTTP 2xx/3xx); 服务端是否认账由调用方拉任务中心确认。
     */
    public static boolean replayExp(String taskId, String taskType, String jumpUrl) {
        try {
            String spmUrl = "a21i0.28763914.tasklist." + (taskId == null ? "" : taskId);
            boolean goodsFall = isGoodsFall(taskType, jumpUrl);
            String scene = goodsFall ? "alisports.goods-fall.common" : "aes.1.1";
            String pid = goodsFall ? "huodong_taobao_com" : "sGAwd4";
            String spmCnt = goodsFall
                    ? "a21i0.28929686.0.0." + randHex(14)
                    : "a21i0.handi2.0.0." + randHex(14);

            // 身份字段(2026-12-13 22:02 账号1真机抓包实测值, 短期内稳定)
            String cna = "8rykI5Z3GSsCAWX5Br1t3sY7";
            String uidaplus = "795703291";
            String aliuid = "tKYi0HC4r4591w-bD3CjTg";
            String nick = "tb0853241_88";

            // gokey: URL-encoded 的 key=value 串
            StringBuilder gk = new StringBuilder();
            gk.append("uidaplus=").append(uidaplus);
            gk.append("&spm-url=").append(spmUrl);
            gk.append("&spm-pre=");
            gk.append("&spm-cnt=").append(spmCnt);
            gk.append("&_f_t=false");
            gk.append("&pid=").append(pid);
            gk.append("&ps_i=").append(UUID.randomUUID().toString());
            gk.append("&x-slib-aplus=0.3.5");
            gk.append("&app=alipay");
            gk.append("&aliuid=").append(aliuid);
            gk.append("&chn=").append(CHN);
            gk.append("&appId=h5");
            gk.append("&miniAppVersion=");
            gk.append("&miniAppEnv=");
            gk.append("&sdk_version=3.3.16");
            gk.append("&pv_id=").append(UUID.randomUUID().toString());
            gk.append("&uid=").append(aliuid);
            gk.append("&user_type=20");
            gk.append("&env=prod");
            gk.append("&platform=web");
            gk.append("&language=zh-CN");
            gk.append("&sr=412x915");
            gk.append("&scr=412x915");
            gk.append("&dpi=3.5");
            gk.append("&timezone_offset=-480");
            gk.append("&jsver=aplus.js");
            gk.append("&lver=1.13.29");
            gk.append("&_g_encode=utf-8");
            String gokey = URLEncoder.encode(gk.toString(), "UTF-8");

            JSONObject body = new JSONObject();
            body.put("gmkey", "EXP");
            body.put("gokey", gokey);
            body.put("cna", cna);
            body.put("spm-cnt", spmCnt);
            body.put("spm-url", spmUrl);
            body.put("_gr_uid_", uidaplus);
            body.put("uidaplus", uidaplus);
            body.put("logtype", "2");
            body.put("nick", nick);
            body.put("scr", "412x915");
            String pUrl = jumpUrl == null ? ("https://huodong.taobao.com/wow/lion/browseRewards?asTaskId="
                    + taskId + "&spm=" + spmUrl + "&chn=" + CHN) : jumpUrl;
            body.put("_p_url", URLEncoder.encode(pUrl, "UTF-8"));

            String target = "https://wgo.mmstat.com/" + scene;
            HttpURLConnection c = (HttpURLConnection) new URL(target).openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestProperty("Content-Type", "application/json;charset=UTF-8");
            c.setRequestProperty("User-Agent", alipayUa());
            byte[] data = body.toString().getBytes("UTF-8");
            OutputStream os = c.getOutputStream();
            os.write(data);
            os.flush();
            os.close();
            int code = c.getResponseCode();
            try {
                c.disconnect();
            } catch (Throwable ignored) {
            }
            Log.sports("体育游乐记📡 重放曝光: task=" + taskId + " scene=" + scene + " http=" + code);
            return code >= 200 && code < 400;
        } catch (Throwable t) {
            Log.debug("[Sports] replayExp err: " + t);
            return false;
        }
    }

    private static boolean isGoodsFall(String taskType, String jumpUrl) {
        if (jumpUrl != null && (jumpUrl.contains("browseRewards") || jumpUrl.contains("huodong.taobao.com"))) {
            return true;
        }
        return "BROWSE_PAGE".equals(taskType);
    }

    private static String randHex(int len) {
        String s = UUID.randomUUID().toString().replace("-", "");
        return s.length() >= len ? s.substring(0, len) : s;
    }

    private static String alipayUa() {
        // 现值取自运行设备，避免把某一台机器的型号/构建号写死在源码里
        final String rel = android.os.Build.VERSION.RELEASE;
        final String model = android.os.Build.MODEL == null ? "" : android.os.Build.MODEL;
        final String buildId = android.os.Build.ID == null ? "" : android.os.Build.ID;
        final String device = buildId.length() == 0 ? model : model + " Build/" + buildId;
        return "Mozilla/5.0 (Linux; Android " + rel + "; " + device + "; wv) "
                + "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/126.0.6478.122 "
                + "Mobile Safari/537.36 AliApp(AP/12.12.50.8000) AlipayClient/12.12.50.8000 "
                + "Language/zh-Hans Region/CN";
    }

    /**
     * 点商品上报(2026-12-13 06:24 抓包实录, 每条 SUCCESS)。
     *
     * <p>宿主请求: {@code {"extendParams":"{\"chn\":\"alipay.zfbsy.gg\",
     * \"dis-point\":\"a21i0.28763914.tasklist.40188\"}","itemId":"<商品id>",
     * "itemType":"CPS","taskId":40188}}。购物车点商品类任务靠它累计 hasClickItemNum。
     */
    public static MtopSender.Result itemClickTask(final String taskId, final String itemId,
                                                 final String itemType) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject ep = new JSONObject();
                    ep.put("chn", CHN);
                    ep.put("dis-point", "a21i0.28763914.tasklist." + taskId);
                    JSONObject data = new JSONObject();
                    data.put("extendParams", ep.toString());
                    data.put("itemId", itemId == null ? "" : itemId);
                    data.put("itemType", StringUtil.isEmpty(itemType) ? "CPS" : itemType);
                    data.put("taskId", Long.parseLong(taskId.trim()));
                    return MtopSender.send(API_ITEM_CLICK, VERSION, data.toString(), true, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "itemClickTask err:", t);
                    return null;
                }
            }
        });
    }

    /**
     * 拉购物车商品列表, 返回 getAds 的完整 data(含 goodsAdItems、tabList.tabId 等)。
     *
     * <p>2026-12-13 06:23 抓包实录: 宿主点「看看购物车商品」(taskId 40188) 后, 页面调
     * {@code goodsad.getAds}(moduleId=505, pageNo=1, pageSize=10), 响应
     * {@code data.goodsAdItems[]} 每个商品含 strItemId(即 itemclick 的 itemId) 与
     * reportExt(即 report.click 埋点的商品字段)。spm 仅作埋点归因, 用固定值即可。
     */
    public static JSONObject goodsAdBody() {
        MtopSender.Result r = withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject data = new JSONObject();
                    data.put("apiVersion", VERSION);
                    data.put("deviceOs", "android");
                    data.put("moduleId", 505);
                    data.put("pageNo", 1);
                    data.put("pageSize", 10);
                    data.put("spm", "a21i0.47045326");
                    data.put("tabId", "");
                    return MtopSender.send(API_GOODS_AD, VERSION, data.toString(), false, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "goodsAdBody err:", t);
                    return null;
                }
            }
        });
        if (r == null || !r.ok) {
            Log.sports("体育游乐记: 购物车商品列表拉取失败(" + (r == null ? "无响应" : r.brief()) + ")");
            return new JSONObject();
        }
        JSONObject body = r.body();
        return body == null ? new JSONObject() : body;
    }

    /**
     * 购物车商品点击埋点。2026-12-14 抓包定论: itemclick 之前必须发这条
     * {@code goodsad.report.click}, 服务端才会在随后 itemclick 里累计 hasClickItemNum;
     * 纯 itemclick 实测 5 次 SUCCESS 但 0 计数。
     */
    public static MtopSender.Result goodsAdReportClick(final String taskId, final JSONObject item,
                                                      final String moduleId, final String tabId,
                                                      final String spm, final int goodsFallIdx) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject re = item == null ? null : item.optJSONObject("reportExt");
                    if (re == null) {
                        re = new JSONObject();
                    }
                    JSONObject ext = new JSONObject();
                    ext.put("catid", re.optString("catid", ""));
                    ext.put("p_dp", re.optString("p_dp", ""));
                    ext.put("p_ir", re.optString("p_ir", ""));
                    ext.put("p_mp", re.optString("p_mp", ""));
                    ext.put("p_tp", re.optString("p_tp", ""));
                    ext.put("p_up", re.optString("p_up", ""));
                    ext.put("p_ca", re.optString("p_ca", ""));
                    ext.put("pict", re.optString("pict", ""));
                    ext.put("pid", re.optString("pid", ""));
                    ext.put("sig", re.optString("sig", ""));
                    ext.put("module_id", "M_" + moduleId);
                    ext.put("tab_id", "T_" + tabId);
                    ext.put("version", "0.1.23");
                    long now = System.currentTimeMillis();
                    ext.put("req_session_id", now);
                    ext.put("tab_session_id", now);
                    ext.put("taskId", taskId);
                    ext.put("taskType", "ITEM_CLICK_TASK");
                    ext.put("kw_input_type", "");
                    ext.put("keyword", "");
                    ext.put("auto_clk_hide", true);
                    ext.put("type", "CPS");
                    ext.put("cna", cnaOf());
                    ext.put("chn", CHN);
                    ext.put("spm", "a21i0.28763914.tasklist." + taskId);

                    JSONObject data = new JSONObject();
                    data.put("ext", ext.toString());
                    data.put("moduleId", Integer.parseInt(moduleId));
                    data.put("spmId", spm + ".goods-fall." + goodsFallIdx);
                    data.put("strItemId", item == null ? "" : item.optString("strItemId", ""));
                    data.put("tabId", tabId);
                    return MtopSender.send(API_GOODS_AD_CLICK, VERSION, data.toString(), true, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "goodsAdReportClick err:", t);
                    return null;
                }
            }
        });
    }

    /** 从支付宝 Cookie 里取 cna(埋点设备指纹), 取不到返回空串。 */
    private static String cnaOf() {
        try {
            String ck = android.webkit.CookieManager.getInstance().getCookie("https://www.alipay.com");
            if (ck != null) {
                for (String part : ck.split(";")) {
                    String[] kv = part.trim().split("=", 2);
                    if (kv.length == 2 && "cna".equals(kv[0].trim())) {
                        return kv[1].trim();
                    }
                }
            }
        } catch (Throwable ignore) {
        }
        return "";
    }

    /**
     * 领取某个已完成任务的奖励。抓包实测: 请求体只有 taskId, 且必须带 wua 签名。
     * token 失效时会自动作废缓存重试一次。
     */
    public static MtopSender.Result claimTaskReward(final String taskId) {
        return withToken(new TokenCall() {
            @Override
            public MtopSender.Result run(String token) {
                try {
                    JSONObject data = new JSONObject();
                    data.put("taskId", taskId == null ? "" : taskId);
                    return MtopSender.send(API_CLAIM_TASK, VERSION, data.toString(), true, authHeaders(token));
                } catch (Throwable t) {
                    Log.err(TAG, "claimTaskReward err:", t);
                    return null;
                }
            }
        });
    }

    /** 领奖返回里实际到手的体力(grantResult.pointNum), 解析不到返回 -1。 */
    public static int claimedPoints(MtopSender.Result result) {
        JSONObject grant = grantResultOf(result);
        return grant == null ? -1 : toInt(grant.optString("pointNum"), -1);
    }

    /** 领奖返回里实际到手的卡币(grantResult.kabiNum, 部分任务没有), 解析不到返回 -1。 */
    public static int claimedKabi(MtopSender.Result result) {
        JSONObject grant = grantResultOf(result);
        return grant == null ? -1 : toInt(grant.optString("kabiNum"), -1);
    }

    private static JSONObject grantResultOf(MtopSender.Result result) {
        if (result == null || !result.ok) {
            return null;
        }
        JSONObject body = result.body();
        return body == null ? null : body.optJSONObject("grantResult");
    }

    /** 失败的返回其实是「该任务已领过」——属于可忽略的幂等结果, 不该当报错记。 */
    public static boolean isAlreadyClaimed(MtopSender.Result result) {
        if (result == null || result.ok) {
            return false;
        }
        String s = (result.retText + " " + result.retCode + " " + result.failReason).toUpperCase(java.util.Locale.ROOT);
        return s.contains("已领取") || s.contains("HAVE_RECEIVE") || s.contains("HAS_RECEIVE")
                || s.contains("HASRECEIVE") || s.contains("ALREADY_RECEIVE") || s.contains("REPEAT");
    }

    // ═══════════════════════════ 任务中心解析 ═══════════════════════════

    /** 任务中心任务: 奖励体力值从 subAddInfo("1000体力") 里取。 */
    public static final class TaskItem {

        public final String taskId;
        public final String pitId;
        public final String type;
        public final String title;
        public final String subHead;
        public final String status;
        public final int reward;
        public final int finishCount;
        public final int goalFinishCount;
        public final int browseTime;
        public final boolean online;
        /** taskData 原始 JSON(排障/取跳转地址用, 可能为空)。 */
        public final String rawData;
        /** 整条 task 的原始 JSON(排障用, 跳转地址可能不在 taskData 里)。 */
        public final String rawTask;
        /** 「去完成」按钮的真实跳转地址(notFinishLink, 空则取 finishLink)。 */
        public final String jumpLink;

        TaskItem(String taskId, String pitId, String type, String title, String subHead, String status, int reward,
                 int finishCount, int goalFinishCount, int browseTime, boolean online, String rawData,
                 String rawTask, String jumpLink) {
            this.taskId = taskId;
            this.pitId = pitId;
            this.type = type;
            this.title = title;
            this.subHead = subHead;
            this.status = status;
            this.reward = reward;
            this.finishCount = finishCount;
            this.goalFinishCount = goalFinishCount;
            this.browseTime = browseTime;
            this.online = online;
            this.rawData = rawData;
            this.rawTask = rawTask;
            this.jumpLink = jumpLink == null ? "" : jumpLink;
        }

        /** 跳转地址: 优先任务自带的 notFinishLink/finishLink, 否则在 taskData 里找 alipays 链接。 */
        public String jumpUrl() {
            if (!StringUtil.isEmpty(jumpLink)) {
                return jumpLink;
            }
            return jumpUrlOf(rawData);
        }

        /** 任务目标是否已达(regardless of 领取)。 */
        public boolean done() {
            return goalFinishCount > 0 && finishCount >= goalFinishCount;
        }

        /** 抓包实测: status=2 表示已完成并已领取。 */
        public boolean claimed() {
            return "2".equals(status);
        }

        /** 已完成但还没领: 需要去活动页点「领取」的那类。 */
        public boolean claimable() {
            return done() && !claimed() && online;
        }

        /**
         * 是否能靠「preDone → 等浏览秒数 → done」自动完成。
         *
         * <p>真机实测: BROWSE_PAGE 与 LINK_CLICK 可以; BROWSE_EXTERNAL_PAGE / MINI_APP_INDEX_VISIT
         * 必须真实跳到目标页面并让页面自己上报, 直接调 done 会返回
         * {@code NOT_SUPPORT_CURRENT_REQUEST}, 因此不在这里硬做。
         * 下单类和多日游玩类需要真实交易/连续几天, 同样不处理。
         */
        public boolean autoCompletable() {
            if (!online || done() || claimed()) {
                return false;
            }
            // 2026-12-13 01:46 抓包定论:
            //   BROWSE_PAGE / LINK_CLICK —— preDone 即可, 不跳页(纯接口就能落库);
            //   BROWSE_EXTERNAL_PAGE / MINI_APP_INDEX_VISIT —— 必须真的打开目标页让页面加载,
            //   交给 SesameSports.completeExternalByCombo 走「preDone → 拉起 → 停留 → 返回」,
            //   这里排除掉, 免得纯 API 再空跑一遍刷重复上报。
            return "BROWSE_PAGE".equals(type) || "LINK_CLICK".equals(type);
        }

        /** preDone 到 done 之间需要停留的毫秒数。 */
        public long browseWaitMs() {
            int seconds = browseTime > 0 ? browseTime : 3;
            return seconds * 1000L + 800L;
        }

        @Override
        public String toString() {
            return title + "[" + type + ", " + reward + "体力, 完成 " + finishCount + "/" + goalFinishCount
                    + ", status=" + status + ", 浏览=" + browseTime + "s]";
        }
    }

    /** 解析任务中心返回的任务列表(失败返回空表)。 */
    public static List<TaskItem> parseTasks(MtopSender.Result result) {
        List<TaskItem> list = new ArrayList<>();
        if (result == null || !result.ok) {
            return list;
        }
        JSONObject body = result.body();
        JSONArray groups = body == null ? null : body.optJSONArray("groups");
        if (groups == null) {
            return list;
        }
        for (int i = 0; i < groups.length(); i++) {
            JSONObject group = groups.optJSONObject(i);
            JSONArray tasks = group == null ? null : group.optJSONArray("tasks");
            if (tasks == null) {
                continue;
            }
            for (int j = 0; j < tasks.length(); j++) {
                JSONObject task = tasks.optJSONObject(j);
                if (task == null) {
                    continue;
                }
                String id = task.optString("taskId");
                if (StringUtil.isEmpty(id)) {
                    continue;
                }
                String sub = task.optString("subAddInfo");
                JSONObject taskData = task.optJSONObject("taskData");
                int browseTime = taskData == null ? 0 : toInt(taskData.optString("browseTime"), 0);
                String notFinishLink = task.optString("notFinishLink");
                String finishLink = task.optString("finishLink");
                list.add(new TaskItem(id, task.optString("pitId"), task.optString("taskType"),
                        task.optString("taskMainHead"), task.optString("taskSubHead"), task.optString("status"),
                        rewardOf(sub), toInt(task.optString("finishCount"), 0),
                        toInt(task.optString("goalFinishCount"), 0), browseTime,
                        "1".equals(task.optString("taskOnlineStatus")),
                        taskData == null ? "" : taskData.toString(), task.toString(),
                        StringUtil.isEmpty(notFinishLink) ? finishLink : notFinishLink));
            }
        }
        return list;
    }

    /**
     * 在 taskData 里找跳转地址。
     *
     * <p>不同活动版本字段名不统一, 按 http(s)/alipays 前缀扫一遍值, 拿到就用,
     * 都没有则返回空串(调用方回退到 preDone → done 的上报方式)。
     */
    private static String jumpUrlOf(String raw) {
        if (StringUtil.isEmpty(raw)) {
            return "";
        }
        try {
            JSONObject data = new JSONObject(raw);
            java.util.Iterator<String> it = data.keys();
            while (it.hasNext()) {
                String key = it.next();
                String v = data.optString(key);
                if (looksLikeUrl(v)) {
                    return v;
                }
            }
            return "";
        } catch (Throwable ignore) {
            return "";
        }
    }

    private static boolean looksLikeUrl(String v) {
        if (StringUtil.isEmpty(v) || v.length() < 10) {
            return false;
        }
        String s = v.trim().toLowerCase(java.util.Locale.ROOT);
        return s.startsWith("http://") || s.startsWith("https://") || s.startsWith("alipays://");
    }

    /** 今日已完成的任务数(任务中心字段 taskFinishedCountToday)。 */
    public static int finishedToday(MtopSender.Result result) {
        if (result == null || !result.ok) {
            return -1;
        }
        JSONObject body = result.body();
        return body == null ? -1 : toInt(body.optString("taskFinishedCountToday"), -1);
    }

    /** 从 "3000体力" 这类文案里抠出体力数。 */
    private static int rewardOf(String subAddInfo) {
        if (StringUtil.isEmpty(subAddInfo)) {
            return 0;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < subAddInfo.length(); i++) {
            char c = subAddInfo.charAt(i);
            if (c >= '0' && c <= '9') {
                sb.append(c);
            } else if (sb.length() > 0) {
                break;
            }
        }
        return toInt(sb.toString(), 0);
    }

    private static int toInt(String text, int def) {
        if (StringUtil.isEmpty(text)) {
            return def;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (Throwable ignore) {
            return def;
        }
    }

    // ═══════════════════════════ 公共 ═══════════════════════════

    /** 体育游乐记接口统一请求头: alty_ext + alty_sso_token。 */
    public static java.util.Map<String, String> authHeaders(String token) {
        return SesameDogAuth.ssoHeaders(token);
    }

    /** playingRecordId 抓包是数值, 能转数值就按数值发, 避免服务端类型校验失败。 */
    private static Object recordIdValue(String id) {
        if (StringUtil.isEmpty(id)) {
            return "";
        }
        try {
            return Long.parseLong(id.trim());
        } catch (Throwable ignore) {
            return id;
        }
    }

    /**
     * 取 token 调接口; 若是 token 失效类失败, 作废缓存后强刷一次再试。
     * 返回 null 表示无法执行(没有任何可用 token)。
     */
    private static MtopSender.Result withToken(TokenCall call) {
        MtopSender.Result last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            String token = SesameDogAuth.ensureToken(attempt > 0);
            if (StringUtil.isEmpty(token)) {
                return last;
            }
            last = call.run(token);
            if (last == null || last.ok || !last.isAuthExpired()) {
                return last;
            }
            Log.sports("体育游乐记: 接口返回 " + last.brief() + ", 作废 token 后重试一次");
            SesameDogAuth.invalidate();
        }
        return last;
    }
}
