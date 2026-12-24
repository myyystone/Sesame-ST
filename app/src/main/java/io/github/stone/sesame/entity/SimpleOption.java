package io.github.stone.sesame.entity;

/**
 * 通用「id + 名称」选项（2026-12-11 新增，供 SelectOneModelField 等下拉使用）。
 */
public class SimpleOption extends IdAndName {

    public SimpleOption(String id, String name) {
        this.id = id;
        this.name = name;
    }
}
