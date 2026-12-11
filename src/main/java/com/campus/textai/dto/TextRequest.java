package com.campus.textai.dto;

/**
 * 通用文本请求体：各 NLP 功能接口共用
 */
public class TextRequest {

    /** 待分析文本 */
    private String text;

    /** 返回数量（关键词数 / 候选类别数等），可为空 */
    private Integer topN;

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public Integer getTopN() {
        return topN;
    }

    public void setTopN(Integer topN) {
        this.topN = topN;
    }
}
