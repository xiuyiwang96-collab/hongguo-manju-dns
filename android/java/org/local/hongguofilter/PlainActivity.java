// SPDX-License-Identifier: GPL-2.0-or-later
package org.local.hongguofilter;
import android.app.*;
import android.os.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import android.view.*;
import android.widget.*;

/** Shared typography and spacing; no card or illustration system. */
public abstract class PlainActivity extends Activity {
    protected static final int PAPER=0xfffafaf7,INK=0xff242423,MUTED=0xff72726c,LINE=0xffdeded8;
    protected LinearLayout page;
    protected int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
    protected TextView text(String label,int size,int color,boolean medium){TextView t=new TextView(this);t.setText(label);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create(medium?"sans-serif-medium":"sans-serif",Typeface.NORMAL));t.setIncludeFontPadding(false);return t;}
    protected LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    protected LinearLayout.LayoutParams full(int height){return new LinearLayout.LayoutParams(-1,height<0?height:dp(height));}
    protected void gap(LinearLayout parent,int n){parent.addView(new View(this),new LinearLayout.LayoutParams(1,dp(n)));}
    protected void rule(LinearLayout parent){View line=new View(this);line.setBackgroundColor(LINE);parent.addView(line,new LinearLayout.LayoutParams(-1,Math.max(1,dp(0.5f))));}
    protected Button link(String label){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextSize(15);b.setTextColor(INK);b.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));b.setPadding(dp(8),0,dp(8),0);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setStateListAnimator(null);b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x10000000),new ColorDrawable(Color.TRANSPARENT),new ColorDrawable(Color.WHITE)));return b;}
    protected void header(String name,Button left,Button right){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);if(left!=null)row.addView(left,new LinearLayout.LayoutParams(dp(60),dp(48)));TextView heading=text(name,left==null?25:22,INK,true);row.addView(heading,new LinearLayout.LayoutParams(0,dp(48),1));heading.setGravity(Gravity.CENTER_VERTICAL);if(right!=null)row.addView(right,new LinearLayout.LayoutParams(dp(60),dp(48)));page.addView(row);gap(page,16);rule(page);}
    protected void infoRow(LinearLayout parent,String label,TextView value){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);TextView key=text(label,14,MUTED,false);row.addView(key,new LinearLayout.LayoutParams(0,-2,1));value.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);row.addView(value,new LinearLayout.LayoutParams(-2,-2));LinearLayout.LayoutParams p=full(-2);p.topMargin=dp(19);p.bottomMargin=dp(19);parent.addView(row,p);}
    @Override public void onCreate(Bundle state){super.onCreate(state);getWindow().setStatusBarColor(PAPER);getWindow().setNavigationBarColor(PAPER);getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);FrameLayout frame=new FrameLayout(this);frame.setBackgroundColor(PAPER);setContentView(frame);frame.setOnApplyWindowInsetsListener((v,i)->{int top,bottom;if(Build.VERSION.SDK_INT>=30){Insets x=i.getInsets(WindowInsets.Type.systemBars());top=x.top;bottom=x.bottom;}else{top=i.getSystemWindowInsetTop();bottom=i.getSystemWindowInsetBottom();}v.setPadding(0,top,0,bottom);return i;});frame.requestApplyInsets();ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);frame.addView(scroll,new FrameLayout.LayoutParams(-1,-1));page=column();page.setPadding(dp(24),dp(16),dp(24),dp(20));scroll.addView(page);}
}
