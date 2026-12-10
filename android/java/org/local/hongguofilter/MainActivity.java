// SPDX-License-Identifier: GPL-2.0-or-later
package org.local.hongguofilter;
import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.VpnService;
import android.os.*;
import android.view.*;
import android.widget.*;

public final class MainActivity extends PlainActivity {
    private TextView status,summary,network;
    private Switch control;
    private boolean updating,launching;
    private long launchAt;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable refresh=new Runnable(){public void run(){render();handler.postDelayed(this,750);}};
    @Override public void onCreate(Bundle saved){super.onCreate(saved);
        Button details=link("详情");details.setOnClickListener(v->startActivity(new Intent(this,DetailsActivity.class)));header("广告过滤",null,details);
        gap(page,32);
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout words=column();words.addView(text("过滤状态",12,MUTED,false));gap(words,10);status=text("未开启",30,INK,false);words.addView(status);row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        control=new Switch(this);control.setShowText(false);control.setSplitTrack(false);control.setSwitchMinWidth(dp(54));control.setPadding(dp(8),dp(24),0,0);control.setMinHeight(dp(56));GradientDrawable track=new GradientDrawable();track.setSize(dp(46),dp(28));track.setCornerRadius(dp(14));track.setColor(INK);control.setTrackDrawable(track);GradientDrawable thumb=new GradientDrawable();thumb.setShape(GradientDrawable.OVAL);thumb.setSize(dp(24),dp(24));thumb.setColor(0xfffdfdfb);thumb.setStroke(dp(0.5f),0xffc3c3bd);control.setThumbDrawable(thumb);control.setThumbTintList(ColorStateList.valueOf(0xfffdfdfb));control.setTrackTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{INK,0xffcdcdc6}));control.setContentDescription("广告过滤");row.addView(control,new LinearLayout.LayoutParams(-2,dp(64)));page.addView(row);
        gap(page,18);summary=text("开启后，按规则过滤广告请求。",14,MUTED,false);summary.setLineSpacing(dp(5),1);page.addView(summary,full(-2));gap(page,32);rule(page);
        network=text("—",15,INK,false);infoRow(page,"当前网络",network);rule(page);gap(page,23);
        TextView note=text("使用其他 VPN 或领取广告积分前，请先关闭过滤。",13,MUTED,false);note.setLineSpacing(dp(5),1);page.addView(note,full(-2));
        page.addView(new View(this),new LinearLayout.LayoutParams(1,0,1));gap(page,48);
        TextView version=text("0.1.4  /  试用版",12,MUTED,false);page.addView(version,full(-2));
        control.setOnCheckedChangeListener((button,checked)->{if(updating)return;boolean enabled=FilterService.enabled||FilterService.running||FilterService.stopIncomplete;if(!checked&&enabled){FilterService.requestStop(this);launching=false;render();}else if(checked&&!enabled){render();requestStart();}});render();
    }
    private void render(){if(status==null)return;boolean enabled=FilterService.enabled||FilterService.running;
        if(enabled)launching=false;
        if(launching&&SystemClock.elapsedRealtime()-launchAt>12000){launching=false;getSharedPreferences("state",0).edit().putString("status","启动尚未完成，请到详情复制故障说明").apply();}
        String last=getSharedPreferences("state",0).getString("status","");
        if(FilterService.stopIncomplete){status.setText("停止未完成");summary.setText(last);}
        else if(enabled&&(FilterService.networkWaiting||FilterService.recovering||FilterService.dnsTrouble)){status.setText("等待网络");summary.setText("网络恢复后，会自动尝试重新连接。");}
        else if(enabled&&FilterService.running){status.setText("已开启");summary.setText("正在按规则过滤广告请求。");}
        else if(enabled||launching){status.setText("正在连接");summary.setText("正在检查当前网络，请稍候。");}
        else{status.setText("未开启");boolean error=last.startsWith("D106")||last.startsWith("S202")||last.contains("失败")||last.contains("不兼容")||last.contains("撤销")||last.contains("未允许")||last.contains("未授予")||last.contains("尚未完成")||last.contains("持续不可用");summary.setText(error?last:"开启后，按规则过滤广告请求。");}
        updating=true;control.setChecked(enabled||FilterService.stopIncomplete);control.setEnabled(!(launching&&!enabled));control.setAlpha(control.isEnabled()?1f:0.5f);updating=false;
        network.setText(enabled?FilterService.networkLabel:"—");
    }
    private void requestStart(){if(FilterService.isStopping()){Toast.makeText(this,"上次连接正在关闭，请稍候再开启",Toast.LENGTH_SHORT).show();return;}try{if(FilterService.hasVpn(this)){new AlertDialog.Builder(this).setTitle("请先停止其他 VPN").setMessage("过滤与其他 VPN 共用系统通道，请先在原 App 中停止 VPN。").setPositiveButton("知道了",null).show();return;}Intent consent=VpnService.prepare(this);if(consent!=null)startActivityForResult(consent,7);else launch();}catch(RuntimeException ex){getSharedPreferences("state",0).edit().putString("status","系统未允许启动，请到详情复制故障说明").apply();render();}}
    private void launch(){launching=true;launchAt=SystemClock.elapsedRealtime();getSharedPreferences("state",0).edit().putString("status","正在请求启动").apply();render();try{startForegroundService(new Intent(this,FilterService.class));}catch(RuntimeException ex){launching=false;getSharedPreferences("state",0).edit().putString("status","系统未允许启动，请保持页面在前台后重试").apply();render();}}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==7){if(result==RESULT_OK)launch();else{getSharedPreferences("state",0).edit().putString("status","系统未授予 VPN 权限，过滤未开启").apply();render();}}}
    @Override protected void onResume(){super.onResume();handler.post(refresh);}
    @Override protected void onPause(){handler.removeCallbacks(refresh);super.onPause();}
}
