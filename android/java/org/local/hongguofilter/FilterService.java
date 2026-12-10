// SPDX-License-Identifier: GPL-2.0-or-later
package org.local.hongguofilter;

import android.app.*;
import android.content.*;
import android.net.*;
import android.os.*;
import android.system.OsConstants;
import android.system.Os;
import android.system.StructPollfd;
import android.system.ErrnoException;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import ip.UDPPacket;

public final class FilterService extends VpnService {
    private static volatile FilterService instance;
    public static volatile boolean running=false;
    public static volatile boolean stopIncomplete=false;
    public static volatile boolean enabled=false,networkWaiting=false,recovering=false,dnsTrouble=false;
    public static volatile String networkLabel="尚未连接";
    private volatile Network currentNetwork;
    private volatile String networkFingerprint="";
    private final Set<Network> lostNetworks=ConcurrentHashMap.newKeySet();
    private final HandoverPolicy handover=new HandoverPolicy();
    private final ScheduledExecutorService networkExecutor=Executors.newSingleThreadScheduledExecutor();
    private final java.util.concurrent.atomic.AtomicBoolean refreshPending=new java.util.concurrent.atomic.AtomicBoolean();
    private int rebuildAttempts;

    public static final AtomicInteger queries=new AtomicInteger(), blocks=new AtomicInteger(), controls=new AtomicInteger();
    public static volatile String packetInfo="尚无报文";
    private volatile boolean closing=false;
    private ParcelFileDescriptor tun;
    private FileDescriptor descriptor;
    private Thread reader;
    private DnsCodec codec;
    private ConnectivityManager connectivity;
    private boolean callbackRegistered;
    private static final class PrivateDnsException extends IOException {
        PrivateDnsException(){super("系统私人 DNS 已激活，请先停止本过滤或手动关闭私人 DNS");}
    }
    private final ConnectivityManager.NetworkCallback callback=new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) { lostNetworks.remove(n); requestNetworkRefresh(); }
        @Override public void onLost(Network n) {
            lostNetworks.add(n);
            if (n.equals(currentNetwork)) { networkWaiting=true; handover.changed(SystemClock.elapsedRealtime(),false); }
            requestNetworkRefresh();
        }
        @Override public void onLinkPropertiesChanged(Network n,LinkProperties p) { requestNetworkRefresh(); }
        @Override public void onCapabilitiesChanged(Network n,NetworkCapabilities c) { requestNetworkRefresh(); }
    };
    private final Set<Closeable> sockets=ConcurrentHashMap.newKeySet();
    private final Map<CancellationSignal,CompletableFuture<byte[]>> nativeQueries=new ConcurrentHashMap<>();
    private final ExecutorService starter=Executors.newSingleThreadExecutor();
    private final ThreadPoolExecutor workers=new ThreadPoolExecutor(4,4,0,TimeUnit.SECONDS,new ArrayBlockingQueue<Runnable>(32),new ThreadPoolExecutor.AbortPolicy());
    private void state(String text) { getSharedPreferences("state",0).edit().putString("status",text).apply(); }
    /** All components share this process. Close our own TUN now, even if Android keeps the service bound. */
    public static void requestStop(Context context) {
        FilterService current=instance;
        if (current!=null) {
            synchronized(current) {
                if (current.closing && current.tun==null) { current.state("已停止过滤，原网络设置已恢复"); return; }
            }
            current.finish("已停止过滤，原网络设置已恢复");
        }
        else context.getSharedPreferences("state",0).edit().putString("status","当前未运行过滤").apply();
    }
    public static boolean isStopping() { FilterService current=instance; return current!=null && current.closing; }
    public static boolean hasVpn(Context context) {
        ConnectivityManager cm=(ConnectivityManager)context.getSystemService(CONNECTIVITY_SERVICE);
        for (Network n:cm.getAllNetworks()) {
            NetworkCapabilities c=cm.getNetworkCapabilities(n);
            if (c!=null && c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true;
        }
        return false;
    }
    private Network network() throws IOException {
        Network active=connectivity.getActiveNetwork();
        List<Network> choices=new ArrayList<>(); Map<Network,Integer> scores=new HashMap<>();
        for (Network n:connectivity.getAllNetworks()) {
            if (lostNetworks.contains(n)) continue;
            NetworkCapabilities c=connectivity.getNetworkCapabilities(n); LinkProperties lp=connectivity.getLinkProperties(n);
            if (c!=null && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) && lp!=null && !lp.getDnsServers().isEmpty()) {
                int score=c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)?2:1;
                if (n.equals(active)) score+=10;
                choices.add(n);scores.put(n,score);
            }
        }
        choices.sort((a,b)->Integer.compare(scores.get(b),scores.get(a)));
        if (choices.isEmpty()) throw new IOException("当前网络尚未就绪，正在等待恢复");
        Network n=choices.get(0);LinkProperties lp=connectivity.getLinkProperties(n);
        if (lp==null) throw new IOException("网络正在切换");
        if (Build.VERSION.SDK_INT==28 && lp.isPrivateDnsActive()) throw new PrivateDnsException();
        return n;
    }
    private void requestNetworkRefresh() {
        if (closing || !enabled || !refreshPending.compareAndSet(false,true)) return;
        try { networkExecutor.schedule(()->{refreshPending.set(false); refreshNetwork();},150,TimeUnit.MILLISECONDS); }
        catch (RejectedExecutionException stopped) { refreshPending.set(false); }
    }
    // Run outside callbacks; transiently missing snapshots are retried rather than read before callback updates.
    private void refreshNetwork() {
        if (closing || !enabled) return;
        try {
            Network n=network();LinkProperties lp=connectivity.getLinkProperties(n);
            if (lp==null) throw new IOException("Network changing");
            if (closing || !enabled) return;
            String fingerprint=n.getNetworkHandle()+"/"+lp.getDnsServers().toString();
            if (!fingerprint.equals(networkFingerprint)) {
                handover.changed(SystemClock.elapsedRealtime(),true); rebuildAttempts=0;
                closeSockets(); currentNetwork=n; networkFingerprint=fingerprint;
            }
            NetworkCapabilities c=connectivity.getNetworkCapabilities(n);
            networkLabel=c!=null && c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?"Wi-Fi":c!=null && c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)?"移动数据":"当前网络";
            networkWaiting=false;
            if (running) setUnderlyingNetworks(new Network[]{n});
            else if (recovering) rebuildTunnel(n);
        } catch (PrivateDnsException incompatible) {
            if (!closing && enabled) finish(incompatible.getMessage());
        } catch (IOException unavailable) {
            if (closing || !enabled) return;
            if (!networkWaiting) handover.changed(SystemClock.elapsedRealtime(),false);
            networkWaiting=true; networkLabel="等待网络恢复"; currentNetwork=null; networkFingerprint="";
            closeSockets();
            if (running) setUnderlyingNetworks(null); // No explicitly bound sockets remain during the gap.
        } catch (RuntimeException unavailable) { if (!closing && enabled) dnsTrouble=true; }
    }
    private synchronized void closeSockets() {
        for (Closeable socket:sockets) { try { socket.close(); } catch (IOException ignored) {} }
        sockets.clear();
        for (Map.Entry<CancellationSignal,CompletableFuture<byte[]>> request:nativeQueries.entrySet()) {
            request.getValue().completeExceptionally(new IOException("Network changed or stopped"));request.getKey().cancel();
        }
        nativeQueries.clear();
    }
    private synchronized void establishTunnel(Network n) throws IOException {
        if (closing || !enabled) return;
        tun=new Builder().setSession("追剧广告过滤").setMtu(1500)
            .addAddress("10.111.0.1",32).addDnsServer("10.111.0.2").addRoute("10.111.0.2",32)
            .allowFamily(OsConstants.AF_INET).allowFamily(OsConstants.AF_INET6)
            .setUnderlyingNetworks(new Network[]{n}).setBlocking(false).establish();
        if (tun==null) throw new IOException("系统未建立过滤连接");
        descriptor=tun.getFileDescriptor();running=true;recovering=false;stopIncomplete=false;
        state("过滤已开启");final FileDescriptor fd=descriptor;
        reader=new Thread(()->readLoop(fd),"dns-tun");reader.start();
    }
    private void beginRecovery() {
        synchronized(this) {
            if (closing || !enabled || recovering) return;
            recovering=true;running=false;dnsTrouble=true;networkLabel="正在恢复连接";
            handover.changed(SystemClock.elapsedRealtime(),true);
            try { if (tun!=null) tun.close();tun=null;descriptor=null; }
            catch (IOException ex) { finish("S202：连接关闭异常，请点停止后重新开启");return; }
        }
        requestNetworkRefresh();
    }
    private void rebuildTunnel(Network n) throws IOException {
        if (closing || !enabled) return;
        if (VpnService.prepare(this)!=null) { finish("VPN 权限已撤销，未自动重连");return; }
        if (hasVpn(this)) return; // Wait for our old connection to disappear; never replace another VPN.
        if (++rebuildAttempts>3) { finish("过滤连接反复中断，已停止，请手动重试");return; }
        establishTunnel(n);
    }
    @Override public void onCreate() {
        super.onCreate(); instance=this; connectivity=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        NotificationManager manager=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        manager.createNotificationChannel(new NotificationChannel("filter","广告过滤状态",NotificationManager.IMPORTANCE_LOW));
        Intent intent=new Intent(this,MainActivity.class);
        PendingIntent open=PendingIntent.getActivity(this,0,intent,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Intent stopIntent=new Intent(this,FilterService.class).setAction("STOP");
        PendingIntent stop=PendingIntent.getService(this,1,stopIntent,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification=new Notification.Builder(this,"filter").setSmallIcon(android.R.drawable.ic_menu_view).setContentTitle("追剧广告过滤·试用").setContentText("使用其他 VPN 或领取广告奖励前，请先停止过滤").setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder(null,"停止",stop).build()).build();
        startForeground(1,notification);
    }
    @Override public int onStartCommand(Intent intent,int flags,int id) {
        if (intent!=null && "STOP".equals(intent.getAction())) { finish("已停止"); return START_NOT_STICKY; }
        if (running || reader!=null || closing) return START_NOT_STICKY;
        // Non-sticky: do not reclaim the VPN slot following a crash, revoke, or another VPN.
        enabled=true;networkWaiting=false;recovering=false;dnsTrouble=false;
        reader=new Thread(()->{},"starting");
        state("正在检查原网络 DNS，请稍候");
        starter.execute(()->startFilter());
        return START_NOT_STICKY;
    }
    private void startFilter() {
        try {
            if (hasVpn(this)) throw new IOException("其他 VPN 正在使用，请先手动停止");
            if (VpnService.prepare(this)!=null) throw new IOException("尚未允许系统 VPN 权限");
            codec=new DnsCodec(getAssets().open("rules.txt"));
            Network n=network();
            // Probe native DNS before installing a route, using a public, non-personal test domain.
            byte[] probe=new byte[]{0x48,0x47,1,0,0,1,0,0,0,0,0,0,7,'e','x','a','m','p','l','e',3,'c','o','m',0,0,1,0,1};
            exchange(n,probe);
            synchronized(this) {
                if (closing) return;
                currentNetwork=n;LinkProperties lp=connectivity.getLinkProperties(n);
                networkFingerprint=n.getNetworkHandle()+"/"+(lp==null?"":lp.getDnsServers().toString());
                establishTunnel(n);
                connectivity.registerNetworkCallback(new NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(),callback);
                callbackRegistered=true;
                networkExecutor.scheduleWithFixedDelay(()->{if (!closing && enabled && (networkWaiting||recovering||dnsTrouble)) refreshNetwork();},1,3,TimeUnit.SECONDS);
                requestNetworkRefresh();
            }
        } catch (Exception ex) { finish(ex instanceof IOException?ex.getMessage():"系统未允许过滤，请停止后再试"); }
    }
    private void readLoop(FileDescriptor fd) {
        byte[] buffer=new byte[65535];
        try {
            StructPollfd poll=new StructPollfd(); poll.fd=fd; poll.events=(short)OsConstants.POLLIN;
            while (!closing) {
                int count;
                try {
                    if (Os.poll(new StructPollfd[]{poll},1000)==0) continue;
                    if (closing) break;
                    if ((poll.revents & (OsConstants.POLLERR|OsConstants.POLLHUP|OsConstants.POLLNVAL))!=0) throw new IOException("TUN closed");
                    count=Os.read(poll.fd,buffer,0,buffer.length);
                } catch (ErrnoException ex) {
                    if (ex.errno==OsConstants.EAGAIN || ex.errno==OsConstants.EINTR) continue;
                    throw new IOException(ex);
                }
                if (count<0) break;
                if (count==0) continue;
                final UDPPacket packet;
                try { packet=PacketCodec.query(buffer,count); }
                catch (IOException unsupported) {
                    int protocol=PacketCodec.protocol(buffer,count);
                    controls.incrementAndGet(); packetInfo="非 DNS 报文：协议 "+protocol+"，长度 "+count;
                    if (PacketCodec.isTcpDns(buffer,count)) {
                        if (handover.transitioning(SystemClock.elapsedRealtime())) { byte[] reset=PacketCodec.tcpReset(buffer,count);if(reset!=null)writePacket(reset);continue; }
                        finish("D106：本机发出了 TCP DNS 请求，当前试用版尚不兼容，已恢复原网络");return;
                    }
                    byte[] echo=PacketCodec.echoReply(buffer,count);
                    if (echo!=null) writePacket(echo);
                    // A control/probe packet must not terminate a working DNS service.
                    // Unsupported TCP DNS fails explicitly; other control/malformed packets are discarded.
                    continue;
                }
                try { workers.execute(()->resolve(packet)); }
                catch (RejectedExecutionException full) { replyBusy(packet); }
            }
        } catch (IOException ex) { /* A transient TUN failure can be recovered while permission remains ours. */ }
        finally { if (!closing && enabled) beginRecovery(); }
    }
    private void resolve(UDPPacket packet) {
        if (closing) return;
        try {
            byte[] query=PacketCodec.payload(packet);
            DnsCodec.Question question=DnsCodec.parse(query);
            queries.incrementAndGet(); packetInfo="已收到 DNS 查询";
            byte[] response;
            if (codec.blocked(question.host)) { blocks.incrementAndGet(); response=DnsCodec.error(query,question,3); }
            else {
                Network first=null;response=null;
                try { first=network();response=exchange(first,query); }
                catch (IOException firstFailure) {
                    if (closing) return;
                    try {
                        Network next=network();
                        if (!next.equals(first) || handover.transitioning(SystemClock.elapsedRealtime())) response=exchange(next,query);
                    } catch (IOException retryFailure) { /* Bound retry; the network callback will refresh the next request. */ }
                }
                if (closing || !enabled) return;
                if (response!=null) { handover.success();dnsTrouble=false; }
                else {
                    dnsTrouble=true;requestNetworkRefresh();boolean available;
                    try { network(); available=true; } catch (IOException missing) { available=false; }
                    if (handover.failure(SystemClock.elapsedRealtime(),available)) { finish("当前网络 DNS 持续不可用，已停止并恢复原网络");return; }
                    response=DnsCodec.error(query,question,2);
                }
            }
            // Avoid IP fragmentation and TCP retries to the virtual endpoint.
            if (response.length>1472) response=DnsCodec.error(query,question,2);
            byte[] answer=PacketCodec.reply(packet,response);
            writePacket(answer);
        } catch (Exception ex) { /* Invalid DNS queries are dropped, never logged or forwarded. */ }
    }
    private void replyBusy(UDPPacket packet) {
        try { byte[] q=PacketCodec.payload(packet);writePacket(PacketCodec.reply(packet,DnsCodec.error(q,DnsCodec.parse(q),2))); }
        catch (Exception ignored) {}
    }
    private synchronized void writePacket(byte[] packet) throws IOException {
        if (!closing && descriptor!=null) {
            try { Os.write(descriptor,packet,0,packet.length); }
            catch (ErrnoException ex) { throw new IOException(ex); }
        }
    }
    private byte[] exchange(Network net,byte[] query) throws IOException {
        LinkProperties lp=connectivity.getLinkProperties(net);
        if (lp==null) throw new IOException("网络已断开");
        if (Build.VERSION.SDK_INT>=29 && lp.isPrivateDnsActive()) return nativeExchange(net,query);
        int tried=0;
        for (InetAddress dns:lp.getDnsServers()) {
            if (++tried>2 || closing) break;
            try (DatagramSocket socket=new DatagramSocket(null)) {
                sockets.add(socket);
                if (!protect(socket)) throw new IOException("Cannot protect DNS socket");
                net.bindSocket(socket); socket.connect(dns,53); socket.setSoTimeout(1800);
                socket.send(new DatagramPacket(query,query.length));
                byte[] data=new byte[65507]; DatagramPacket reply=new DatagramPacket(data,data.length);
                socket.receive(reply);
                byte[] result=Arrays.copyOf(data,reply.getLength());
                if (!DnsCodec.validResponse(query,result)) throw new IOException("Invalid DNS response");
                if ((result[2]&2)!=0) result=tcp(net,dns,query);
                return result;
            } catch (IOException ex) { /* Try the next resolver from this same network only. */ }
            finally { sockets.removeIf(s->s instanceof DatagramSocket && ((DatagramSocket)s).isClosed()); }
        }
        throw new IOException("当前网络 DNS 无法连接，过滤未开启或已停止");
    }
    // Android 10+ can preserve the user's current native encrypted-DNS policy without introducing a provider.
    private byte[] nativeExchange(Network net,byte[] query) throws IOException {
        CancellationSignal cancel=new CancellationSignal();CompletableFuture<byte[]> result=new CompletableFuture<>();
        nativeQueries.put(cancel,result);
        try {
            if (closing) throw new IOException("Stopped");
            DnsResolver.getInstance().rawQuery(net,query,DnsResolver.FLAG_NO_CACHE_LOOKUP|DnsResolver.FLAG_NO_CACHE_STORE|DnsResolver.FLAG_NO_RETRY,Runnable::run,cancel,new DnsResolver.Callback<byte[]>() {
                @Override public void onAnswer(byte[] answer,int rcode) {
                    if (DnsCodec.validResponse(query,answer)) result.complete(answer);
                    else result.completeExceptionally(new IOException("Invalid native DNS response"));
                }
                @Override public void onError(DnsResolver.DnsException error) { result.completeExceptionally(new IOException("Native DNS unavailable")); }
            });
            return result.get(4500,TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();throw new IOException("Native DNS interrupted");
        } catch (ExecutionException|TimeoutException|RuntimeException failure) { throw new IOException("系统 DNS 暂未就绪"); }
        finally { nativeQueries.remove(cancel);cancel.cancel(); }
    }
    private byte[] tcp(Network net,InetAddress dns,byte[] query) throws IOException {
        Socket socket=new Socket(); sockets.add(socket);
        try (Socket s=socket) {
            if (!protect(s)) throw new IOException("Cannot protect TCP socket");
            net.bindSocket(s); s.connect(new InetSocketAddress(dns,53),1800); s.setSoTimeout(1800);
            DataOutputStream out=new DataOutputStream(s.getOutputStream()); out.writeShort(query.length); out.write(query); out.flush();
            InputStream in=s.getInputStream(); long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(4);
            byte[] header=readExactly(s,in,2,deadline); int size=DnsCodec.u16(header,0);
            if (size<12 || size>65507) throw new IOException("Invalid TCP DNS size");
            byte[] reply=readExactly(s,in,size,deadline);
            if (!DnsCodec.validResponse(query,reply)) throw new IOException("Invalid TCP DNS response");
            return reply;
        } finally { sockets.remove(socket); }
    }
    private static byte[] readExactly(Socket socket,InputStream in,int size,long deadline) throws IOException {
        byte[] data=new byte[size]; int offset=0;
        while (offset<size) {
            long remaining=TimeUnit.NANOSECONDS.toMillis(deadline-System.nanoTime());
            if (remaining<=0) throw new SocketTimeoutException("DNS deadline");
            socket.setSoTimeout((int)Math.max(1,remaining));
            int n=in.read(data,offset,size-offset); if (n<0) throw new EOFException("Truncated DNS"); offset+=n;
        }
        return data;
    }
    private void finish(String message) {
        boolean closed;
        synchronized(this) {
            if (closing && tun==null && !running) return; // Late worker errors cannot overwrite a completed user stop.
            enabled=false;recovering=false;
            state("正在停止过滤");
            closed=closeAll();
            state(closed ? (message==null?"已停止":message) : "S202：过滤连接关闭异常，尚未确认网络恢复，请再点停止或退出本 App");
        }
        if (closed) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); }
    }
    private synchronized boolean closeAll() {
        closing=true;enabled=false;recovering=false;networkWaiting=false;dnsTrouble=false;networkLabel="尚未连接";
        boolean closed=StopSequence.close(
            () -> { if (tun!=null) tun.close(); tun=null; descriptor=null; },
            () -> { if (callbackRegistered) { callbackRegistered=false; connectivity.unregisterNetworkCallback(callback); } },
            () -> closeSockets(),
            () -> workers.shutdownNow(),
            () -> starter.shutdownNow(),
            () -> networkExecutor.shutdownNow(),
            () -> { if (reader!=null) reader.interrupt(); }
        );
        running=!closed; stopIncomplete=!closed;
        return closed;
    }
    @Override public void onRevoke() { finish("VPN 权限已撤销或其他 VPN 已接管，过滤已停止"); super.onRevoke(); }
    @Override public void onDestroy() { closeAll(); if (instance==this) instance=null; stopForeground(STOP_FOREGROUND_REMOVE); super.onDestroy(); }
}
