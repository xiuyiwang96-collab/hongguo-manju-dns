// SPDX-License-Identifier: GPL-2.0-or-later
package org.local.hongguofilter;
import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.text.NumberFormat;

public final class DetailsActivity extends PlainActivity {
    private TextView processed,blocked,runtime;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable refresh=new Runnable(){public void run(){render();handler.postDelayed(this,750);}};
    @Override public void onCreate(Bundle saved){super.onCreate(saved);Button back=link("返回");back.setOnClickListener(v->finish());header("详情",back,null);
        gap(page,28);page.addView(text("统计",12,MUTED,false));
        processed=text("0",16,INK,false);blocked=text("0",16,INK,false);infoRow(page,"处理请求",processed);rule(page);infoRow(page,"拦截请求",blocked);rule(page);gap(page,14);
        TextView explain=text("仅统计请求，不代表广告条数。退出进程后重置。",12,MUTED,false);explain.setLineSpacing(dp(4),1);page.addView(explain,full(-2));
        gap(page,34);page.addView(text("使用与反馈",12,MUTED,false));gap(page,8);
        menu("使用说明",()->showHelp());rule(page);menu("复制故障说明",()->copyDiagnostic());rule(page);
        gap(page,32);page.addView(text("运行信息",12,MUTED,false));gap(page,13);runtime=text("未开启",13,MUTED,false);runtime.setLineSpacing(dp(5),1);page.addView(runtime,full(-2));
        page.addView(new View(this),new LinearLayout.LayoutParams(1,0,1));gap(page,32);page.addView(text("0.1.4  /  GPL-2.0-or-later",12,MUTED,false));render();
    }
    private void menu(String label,Runnable action){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);TextView title=text(label,16,INK,false);row.addView(title,new LinearLayout.LayoutParams(0,-2,1));row.addView(text("›",24,MUTED,false));row.setPadding(0,dp(17),dp(4),dp(17));row.setMinimumHeight(dp(56));row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x10000000),new ColorDrawable(android.graphics.Color.TRANSPARENT),new ColorDrawable(android.graphics.Color.WHITE)));row.setFocusable(true);row.setContentDescription(label);row.setOnClickListener(v->action.run());page.addView(row,full(-2));}
    private void render(){if(processed==null)return;processed.setText(NumberFormat.getIntegerInstance().format(FilterService.queries.get()));blocked.setText(NumberFormat.getIntegerInstance().format(FilterService.blocks.get()));String state=getSharedPreferences("state",0).getString("status","未开启");runtime.setText("当前网络："+(FilterService.enabled?FilterService.networkLabel:"—")+"\n"+state);}
    private void copyDiagnostic(){String d="广告过滤 v0.1.4 / Android API "+Build.VERSION.SDK_INT+"\n请求开启="+FilterService.enabled+"，连接运行="+FilterService.running+"，等待网络="+FilterService.networkWaiting+"，连接恢复="+FilterService.recovering+"，DNS恢复="+FilterService.dnsTrouble+"\n"+FilterService.networkLabel+"\n"+getSharedPreferences("state",0).getString("status","")+"\n请求="+FilterService.queries.get()+"，拦截="+FilterService.blocks.get()+"，其他="+FilterService.controls.get()+"\n"+FilterService.packetInfo;((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("过滤诊断",d));Toast.makeText(this,"已复制，不含账号、查询域名或网络凭据",Toast.LENGTH_LONG).show();}
    private void showHelp(){String help="开启与停止\n打开首页开关，手动确认系统 VPN 提示；使用完关闭开关即可。切网期间会等待网络并尝试恢复，手动停止或其他 VPN 接管后不会自动重连。系统清理进程或重启手机后，可能仍需手动开启。\n\n其他 VPN 与积分\n使用其他 VPN、看广告领积分前，请先停止过滤。奖励广告可能无法加载。停止后如广告仍未恢复，请退出并重开红果，以排除缓存。\n\n隐私\n4 条规则在本机匹配；其他请求沿用当前网络或系统已选定的 DNS，其提供方可见收到的查询及来源地址。无账号、统计上报、根证书或 HTTPS 解密，不改变网络出口，不读取应用列表，不保存查询域名日志。统计是请求次数，不是广告条数；进程退出后重置。\n\n兼容与恢复\n此版仍待手机实测，不保证全部广告、手机和 App 版本。沿用当前网络 DNS，不需要新增供应商。Android 10+ 可沿用系统原生私人 DNS；Android 9 的私人 DNS 兼容有限。App 自带加密 DNS、直接 IP 可能绕过。常见 IPv4 UDP DNS 可用，稳定网络上的 TCP DNS 仍会提示 D106 并停止。其他 App 共用的匹配域名也受影响。网络异常先停止；不想用直接卸载。不要启用“无 VPN 时阻止连接”。\n\n关于\n版本 0.1.4-candidate，Android 8+ 为编译范围。非红果或手机厂商官方产品。GPL-2.0-or-later；复用 personalDNSfilter 的 3 个报文处理文件，版权已保留。完整源码与许可内置于安装包 assets/source.zip，另有源码 ZIP。";TextView t=text(help,14,INK,false);t.setPadding(dp(24),dp(12),dp(24),dp(12));t.setLineSpacing(dp(5),1);ScrollView scroll=new ScrollView(this);scroll.addView(t);new AlertDialog.Builder(this).setTitle("使用说明与隐私").setView(scroll).setPositiveButton("关闭",null).show();}
    @Override protected void onResume(){super.onResume();handler.post(refresh);}
    @Override protected void onPause(){handler.removeCallbacks(refresh);super.onPause();}
}
