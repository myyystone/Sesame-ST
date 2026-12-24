package io.github.stone.sesame.model.normal.answerAI;

import org.json.JSONObject;

import java.io.File;
import java.util.List;
import java.util.Objects;

import io.github.stone.sesame.data.TokenConfig;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.Log;

/**
 * AI 答题（v21155 起从“账号配置的模块”迁到“设置页 → AI 答题”，全应用一份）。
 * 设置值存 settings.json：aiAnswerEnabled / aiAnswerType / aiTongyiToken / aiGeminiToken /
 * aiTongyiModel / aiGeminiModel。（v21158：去掉旧版 AnswerAI|xxx 全局配置兜底读取）
 */
public class AnswerAI {

    private static final String TAG = AnswerAI.class.getSimpleName();

    /** 读 settings.json 的 values[key]；没有该键返回 null */
    private static String readSetting(String key) {
        try {
            File file = new File(FileUtil.CONFIG_DIRECTORY_FILE, "settings.json");
            if (file.isFile()) {
                String text = FileUtil.readFromFile(file);
                if (text != null && !text.trim().isEmpty()) {
                    JSONObject root = new JSONObject(text);
                    JSONObject vals = root.optJSONObject("values");
                    if (vals != null && vals.has(key)) {
                        return vals.optString(key, "");
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 读设置值，没有键时用默认值 */
    private static String settingOr(String key, String def) {
        String v = readSetting(key);
        return v == null ? def : v;
    }

    public static boolean isEnabled() {
        return "true".equalsIgnoreCase(settingOr("aiAnswerEnabled", "true").trim());
    }

    public static int getAiType() {
        try {
            return Integer.parseInt(settingOr("aiAnswerType", "0").trim());
        } catch (Throwable t) {
            return AIType.TONGYI;
        }
    }

    /** 通义千问模型名（v21157 可配置；空=默认 qwen-flash） */
    public static String getTongyiModel() {
        String v = readSetting("aiTongyiModel");
        if (v == null || v.trim().isEmpty()) {
            return "qwen-flash";
        }
        return v.trim();
    }

    /** Gemini 模型名（v21157 可配置；空=默认 gemini-1.5-flash） */
    public static String getGeminiModel() {
        String v = readSetting("aiGeminiModel");
        if (v == null || v.trim().isEmpty()) {
            return "gemini-1.5-flash";
        }
        return v.trim();
    }

    private static AnswerAIInterface createInterface() {
        switch (getAiType()) {
            case AIType.TONGYI:
                return new TongyiAI(settingOr("aiTongyiToken", ""), getTongyiModel());
            case AIType.GEMINI:
                return new GeminiAI(settingOr("aiGeminiToken", ""), getGeminiModel());
            default:
                return AnswerAIInterface.getInstance();
        }
    }

    /**
     * 设置页「测试 AI 答题」：直接问一次当前配置的 AI（不走百度兜底），返回给人看的结果文字。
     */
    public static String testConnection() {
        try {
            if (!isEnabled()) {
                return "AI 答题开关未开启";
            }
            boolean gemini = getAiType() == AIType.GEMINI;
            String model = gemini ? getGeminiModel() : getTongyiModel();
            String token = settingOr(gemini ? "aiGeminiToken" : "aiTongyiToken", "");
            if (token == null || token.trim().isEmpty()) {
                return "未设置" + (gemini ? " Gemini" : "通义千问") + "令牌";
            }
            String raw = createInterface().getAnswerStr("中国的首都是哪座城市？只回答城市名");
            if (raw == null || raw.trim().isEmpty()) {
                return "失败：接口没返回内容（模型=" + model + "，原因见错误日志）";
            }
            return "成功（模型=" + model + "）：" + raw.trim();
        } catch (Throwable t) {
            return "异常：" + t;
        }
    }

    /**
     * 获取AI回答结果
     *
     * @param text 问题内容
     * @return AI回答结果
     */
    public static String getAnswer(String text) {
        try {
            if (isEnabled()) {
                Log.other("AI🧠答题，问题：[" + text + "]");
                return createInterface().getAnswerStr(text);
            } else {
                Log.other("开始答题，问题：[" + text + "]");
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
        return "";
    }

    public static String getAnswer(String text, List<String> answerList) {
        String answerStr = "";
        try {
            Log.other("知识问答🧠题目[" + text + "]#选项" + answerList);
            if (isEnabled()) {
                AnswerAIInterface answerAIInterface = createInterface();
                Integer answer = answerAIInterface.getAnswer(text, answerList);
                if (answer != null && answer >= 0 && answer < answerList.size()) {
                    answerStr = answerList.get(answer);
                    Log.other("智能回答🧠[" + answerStr + "]");
                } else {
                    Log.other("AI🧠未返回有效答案");
                }
            } else {
                Log.other("AI🧠未启用，不使用AI作答");
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
        try {
            // AI 未启用/未配置、或未返回有效答案时，改用百度搜索兜底（Love 1.6.2）
            if (answerStr.isEmpty() && !answerList.isEmpty()) {
                String baiduAnswer = BaiduAnswerSearch.searchAnswer(text, answerList);
                if (!baiduAnswer.isEmpty()) {
                    answerStr = baiduAnswer;
                    Log.other("百度搜索🤖[" + answerStr + "]");
                } else {
                    Log.other("百度搜索未命中答案");
                }
            }
            // 百度搜索也未命中时统一兜底取第一个选项
            if (answerStr.isEmpty() && !answerList.isEmpty()) {
                answerStr = answerList.get(0);
                Log.other("普通回答🤖[" + answerStr + "]");
            }
            String doubleCheckAnswer = TokenConfig.getAnswer(text);
            if (doubleCheckAnswer != null && !Objects.equals(answerStr, doubleCheckAnswer)) {
                answerStr = doubleCheckAnswer;
                Log.other("检测即将提交错误的回答，已自动纠正!新回答:" + answerStr);
                Log.error("检测即将提交错误的回答，已自动纠正!新回答:" + answerStr);
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
        return answerStr;
    }

    public interface AIType {

        int TONGYI = 0;
        int GEMINI = 1;

        String[] nickNames = {"通义千问", "GEMINI"};
    }
}
