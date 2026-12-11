package com.example.siteguard.matcher;

import com.example.siteguard.model.Api;

/**
 * 一次命中：归一化文本中的区间 + 归一化后的片段。
 */
public record MatchHit(String word, String category, String categoryName, Api.RiskLevel risk,
                       String matchedText, Api.HitField field, int start, int end,
                       String snippet, int snippetStart, int snippetEnd, double confidence) {
}
