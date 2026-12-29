package io.github.mr1nng.alternateplayer;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.*;

final class Ui {
    static final int BG=0xff101619, PANEL=0xff1b2529, RAISED=0xff26343a, INK=0xffeff5f5,
        MUTED=0xffa4b7b9, ACCENT=0xff67e8cc, STROKE=0xff35464d, LIVE=0xffff867e;
    static int dp(Context c,float d){return Math.round(d*c.getResources().getDisplayMetrics().density);}
    static GradientDrawable bg(Context c,int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));return d;}
    static RippleDrawable ripple(Context c,int color,int radius){return new RippleDrawable(ColorStateList.valueOf(0x3467e8cc),bg(c,color,radius),bg(c,Color.WHITE,radius));}
    static LinearLayout column(Context c){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);return l;}
    static LinearLayout row(Context c){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    static TextView text(Context c,String value,int size,int color){TextView t=new TextView(c);t.setText(value);t.setTextSize(size);t.setTextColor(color);return t;}
    static TextView heading(Context c,String value,int size){TextView t=text(c,value,size,INK);t.setTypeface(null,Typeface.BOLD);return t;}
    static Button button(Context c,String title,Runnable action){
        Button b=new Button(c);b.setAllCaps(false);b.setText(title);b.setTextSize(13);b.setTextColor(INK);
        b.setMinHeight(dp(c,48));b.setMinimumHeight(dp(c,48));b.setMinWidth(0);b.setMinimumWidth(0);
        b.setPadding(dp(c,12),dp(c,6),dp(c,12),dp(c,6));b.setBackground(ripple(c,RAISED,10));
        b.setOnClickListener(v->action.run());return b;
    }
    static void addSpaced(LinearLayout l,android.view.View v,int width,int height,int weight,int margin) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(width,height,weight);p.setMargins(0,0,dp(l.getContext(),margin),0);l.addView(v,p);
    }
}
