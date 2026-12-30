package com.cockpitlab.phone;

import android.app.Application;
import android.content.Context;

public final class App extends Application {
    Link link;
    Transfers transfers;
    Updates updates;

    static App of(Context c) { return (App) c.getApplicationContext(); }

    @Override public void onCreate() {
        super.onCreate();
        Kit.init(this);
        link = new Link(this);
        transfers = new Transfers(this, link);
        updates = new Updates(this, link, transfers);
    }
}
