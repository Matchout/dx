package com.dcard.lite;

import android.app.*;
import android.content.res.ColorStateList;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import androidx.core.view.*;

abstract class MediaDialog extends Dialog {
    final Activity host;
    final FrameLayout root;
    final TextView close;
    int dp(int n) { return Math.round(n*host.getResources().getDisplayMetrics().density); }
    MediaDialog(Activity activity) {
        super(activity, android.R.style.Theme_Material_NoActionBar);
        host=activity;
        setOwnerActivity(host);
        Window w=getWindow();
        WindowCompat.setDecorFitsSystemWindows(w,false);
        w.setBackgroundDrawable(new ColorDrawable(0xff090a0d));
        root=new FrameLayout(host);
        root.setBackgroundColor(0xff090a0d);
        setContentView(root);
        w.setLayout(-1,-1);
        WindowCompat.getInsetsController(w,w.getDecorView()).setAppearanceLightStatusBars(false);
        WindowCompat.getInsetsController(w,w.getDecorView()).setAppearanceLightNavigationBars(false);
        ViewCompat.setOnApplyWindowInsetsListener(root,(v,insets)->{
            var b=insets.getInsets(WindowInsetsCompat.Type.systemBars()|WindowInsetsCompat.Type.displayCutout());
            v.setPadding(b.left,b.top,b.right,b.bottom);
            return insets;
        });
        close=button("×",false);
        close.setTextSize(26);
        close.setPadding(0,0,0,dp(2));
        close.setContentDescription("关闭");
        close.setOnClickListener(v -> dismiss());
    }

    void placeClose() {
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.TOP|Gravity.START);
        lp.setMargins(dp(12),dp(8),0,0);
        root.addView(close,lp);
    }

    TextView button(String label,boolean light) {
        TextView t=new TextView(host);
        t.setText(label);
        t.setTextSize(14);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(light?0xff101216:0xffffffff);
        t.setMinHeight(dp(46));
        t.setPadding(dp(18),0,dp(18),0);
        GradientDrawable bg=new GradientDrawable();
        bg.setCornerRadius(dp(28));
        bg.setColor(light?0xfff6f7fa:0xd923252b);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x488da8d2),bg,null));
        return t;
    }
}
