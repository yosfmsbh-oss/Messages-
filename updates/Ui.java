package com.local.messages;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.widget.Button;

/** Shared dialog styling: rounded card, RTL, accent buttons (matches the home menu design). */
final class Ui {
    private Ui(){}
    static boolean dark(Context c){
        return (c.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
    }
    static class Dlg extends AlertDialog.Builder {
        private final Context ctx;
        Dlg(Context c){super(c);ctx=c;}
        @Override public AlertDialog create(){
            final AlertDialog d=super.create();
            final boolean dark=dark(ctx);
            final float density=ctx.getResources().getDisplayMetrics().density;
            GradientDrawable card=new GradientDrawable();
            card.setColor(Color.parseColor(dark?"#2B2B30":"#F0F4F9"));
            card.setCornerRadius(28*density);
            if(d.getWindow()!=null){
                d.getWindow().setBackgroundDrawable(new InsetDrawable(card,Math.round(16*density)));
                d.getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            }
            final int accent=Color.parseColor(dark?"#A8C7FA":"#0B57D0");
            d.setOnShowListener(x->{
                int[] ids={AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL};
                for(int id:ids){Button b=d.getButton(id);if(b!=null)b.setTextColor(accent);}
            });
            return d;
        }
    }
}
