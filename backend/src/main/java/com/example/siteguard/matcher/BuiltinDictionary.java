package com.example.siteguard.matcher;

import com.example.siteguard.model.Api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 内置违禁词库。每个词除了字面量，还带别名：谐音、拼音、英文缩写、繁体由 {@link TraditionalMap} 自动补齐。
 * <p>这里只维护「词 + 别名」的数据，匹配规则在 {@link WordMatcher}。</p>
 */
public final class BuiltinDictionary {

    public record WordDef(String word, List<String> aliases) {

        public WordDef {
            aliases = aliases == null ? Collections.emptyList() : List.copyOf(aliases);
        }
    }

    public record CategoryDef(Api.Category category, String name, Api.RiskLevel risk, List<WordDef> words) {
    }

    private static final List<CategoryDef> ALL = build();

    private static final Map<String, CategoryDef> BY_NAME = index();

    private BuiltinDictionary() {
    }

    public static List<CategoryDef> all() {
        return ALL;
    }

    public static CategoryDef findByCategory(String category) {
        return category == null ? null : BY_NAME.get(category);
    }

    public static int wordCount() {
        int total = 0;
        for (CategoryDef category : ALL) {
            total += category.words().size();
        }
        return total;
    }

    private static Map<String, CategoryDef> index() {
        Map<String, CategoryDef> index = new LinkedHashMap<>(8);
        for (CategoryDef category : ALL) {
            index.put(category.category().name(), category);
        }
        return Collections.unmodifiableMap(index);
    }

    private static List<CategoryDef> build() {
        List<CategoryDef> categories = new ArrayList<>(4);

        categories.add(new CategoryDef(Api.Category.GAMBLING, "赌博", Api.RiskLevel.HIGH, List.of(
                new WordDef("赌博", List.of("堵博", "赌搏", "睹博", "dubo")),
                new WordDef("博彩", List.of("博采", "菠菜", "bocai")),
                new WordDef("赌场", List.of("睹场", "赌城", "casino")),
                new WordDef("网赌", List.of("线上赌博", "网络赌博")),
                new WordDef("赌球", List.of("让球", "滚球", "大小球")),
                new WordDef("六合彩", List.of("六肖", "特码", "liuhecai", "6hc")),
                new WordDef("百家乐", List.of("百家樂", "bjl", "baccarat")),
                new WordDef("老虎机", List.of("老虎機", "slot", "水果机")),
                new WordDef("牌九", List.of("推牌九")),
                new WordDef("德州扑克", List.of("德扑", "holdem", "poker")),
                new WordDef("时时彩", List.of("ssc", "分分彩")),
                new WordDef("幸运飞艇", List.of("飞艇计划", "北京赛车")),
                new WordDef("真人荷官", List.of("荷官", "真人视讯")),
                new WordDef("洗码", List.of("打码", "返水")),
                new WordDef("体育投注", List.of("体育下注", "投注平台")),
                new WordDef("线上赌场", List.of("澳门赌场", "博彩公司", "博彩平台"))
        )));

        categories.add(new CategoryDef(Api.Category.PORN, "色情", Api.RiskLevel.HIGH, List.of(
                new WordDef("色情", List.of("情色", "色情内容")),
                new WordDef("成人视频", List.of("av片", "成人影片", "成人视频网")),
                new WordDef("约炮", List.of("约啪", "同城约")),
                new WordDef("裸聊", List.of("裸体聊天", "视频裸聊")),
                new WordDef("楼凤", List.of("楼风", "上门服务")),
                new WordDef("黄片", List.of("黄色视频", "黄网")),
                new WordDef("嫖娼", List.of("买春", "招嫖")),
                new WordDef("成人网站", List.of("成人网", "色情网站")),
                new WordDef("三级片", List.of("三级电影")),
                new WordDef("艳照", List.of("不雅照", "私密照")),
                new WordDef("买春", List.of("卖淫")),
                new WordDef("成人直播", List.of("福利直播", "深夜直播"))
        )));

        categories.add(new CategoryDef(Api.Category.DRUG, "毒品", Api.RiskLevel.HIGH, List.of(
                new WordDef("冰毒", List.of("meth", "冰妹")),
                new WordDef("海洛因", List.of("白粉", "heroin")),
                new WordDef("大麻", List.of("麻叶", "cannabis")),
                new WordDef("K粉", List.of("k粉", "氯胺酮", "ketamine")),
                new WordDef("摇头丸", List.of("摇头玩", "ecstasy")),
                new WordDef("麻古", List.of("麻果")),
                new WordDef("吗啡", List.of("morphine")),
                new WordDef("笑气", List.of("笑氣", "一氧化二氮")),
                new WordDef("吸毒", List.of("溜冰", "嗑药")),
                new WordDef("贩毒", List.of("贩卖毒品", "卖货")),
                new WordDef("制毒", List.of("制毒工场")),
                new WordDef("迷幻药", List.of("迷奸药", "听话水"))
        )));

        categories.add(new CategoryDef(Api.Category.FRAUD, "诈骗黑产", Api.RiskLevel.MEDIUM, List.of(
                new WordDef("洗钱", List.of("跑分", "跑分平台")),
                new WordDef("卡商", List.of("银行卡四件套", "开卡")),
                new WordDef("刷单", List.of("刷单返利", "刷信誉")),
                new WordDef("杀猪盘", List.of("杀猪盘诈骗", "情感诈骗")),
                new WordDef("传销", List.of("拉人头", "多层分销")),
                new WordDef("资金盘", List.of("庞氏骗局", "互助盘")),
                new WordDef("套现", List.of("套现通道", "信用卡套现")),
                new WordDef("假证", List.of("办证", "假身份证")),
                new WordDef("诈骗", List.of("骗局", "电信诈骗")),
                new WordDef("赌博代理", List.of("代理招募", "博彩代理"))
        )));

        return Collections.unmodifiableList(categories);
    }
}
