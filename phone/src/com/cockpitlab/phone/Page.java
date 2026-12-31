package com.cockpitlab.phone;

import android.view.View;

/** 一页内容。显示时才干活，藏起来就停。 */
abstract class Page {
    final MainActivity a;
    final Link link;
    private View view;
    boolean shown;

    Page(MainActivity a) { this.a = a; link = App.of(a).link; }

    final View view() { return view != null ? view : (view = build()); }

    abstract View build();
    /** 连接或车机状态有变化，每秒一次左右 */
    abstract void update();
    void show() { }
    void hide() { }
    /** 从“更多”里打开的页，名字写在最上面 */
    String title() { return ""; }
    /** 和车机断开以后就没用了 */
    boolean needsCar() { return true; }
    /** 返回 true 表示自己处理了返回键 */
    boolean back() { return false; }
}
