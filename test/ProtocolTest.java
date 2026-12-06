package local.otoscope.viewer;

import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public final class ProtocolTest {
    private static int checks;
    private static void check(boolean ok, String message) {checks++;if(!ok)throw new AssertionError(message);}
    private static void put(byte[] p,int off,int n){for(int i=0;i<4;i++)p[off+i]=(byte)(n>>>(8*i));}
    private static byte[][] packets(byte[] jpeg,int id,int chunk){
        byte[] bytes=Arrays.copyOf(jpeg,jpeg.length+5);put(bytes,bytes.length-4,jpeg.length);
        int count=(bytes.length+chunk-1)/chunk;byte[][] result=new byte[count][];
        for(int i=0;i<count;i++){
            int n=Math.min(chunk,bytes.length-i*chunk);byte[] p=new byte[n+28];
            p[0]=0x55;p[1]=(byte)0xaa;p[2]=(byte)id;p[3]=(byte)(i==count-1?1:0);p[4]=(byte)count;put(p,8,p.length);
            System.arraycopy(bytes,i*chunk,p,28,n);result[i]=p;
        }return result;
    }
    private static byte[] feed(FrameAssembler a,byte[][] ps){byte[] result=null;for(byte[] p:ps){byte[] b=a.accept(p,p.length);if(b!=null)result=b;}return result;}
    public static void main(String[] args)throws Exception{
        BufferedImage image=new BufferedImage(160,120,BufferedImage.TYPE_INT_RGB);
        for(int y=0;y<120;y++)for(int x=0;x<160;x++)image.setRGB(x,y,(x*255/160)<<16 | (y*255/120)<<8 | 90);
        ByteArrayOutputStream out=new ByteArrayOutputStream();ImageIO.write(image,"jpg",out);byte[] jpeg=out.toByteArray();
        FrameAssembler a=new FrameAssembler();byte[][] ps=packets(jpeg,255,300);
        check(Arrays.equals(jpeg,feed(a,ps)),"fragmented real JPEG");
        check(Arrays.equals(jpeg,feed(a,packets(jpeg,0,65500))),"single packet and ID wrap");
        for(int missing=0;missing<ps.length;missing++){
            a.reset();byte[] result=null;for(int i=0;i<ps.length;i++)if(i!=missing){byte[] b=a.accept(ps[i],ps[i].length);if(b!=null)result=b;}
            check(result==null,"dropped fragment "+missing);
        }
        a.reset();for(int i=1;i<ps.length;i++)check(a.accept(ps[i],ps[i].length)==null,"reject tail without JPEG start");
        byte[][] corrupt=packets(jpeg,1,300);corrupt[0][8]++;check(feed(a,corrupt)==null,"bad datagram length");
        corrupt=packets(jpeg,2,300);byte[] end=corrupt[corrupt.length-1];end[end.length-1]=127;check(feed(a,corrupt)==null,"bad frame trailer");
        corrupt=packets(jpeg,3,300);corrupt[corrupt.length-1][4]++;check(feed(a,corrupt)==null,"packet count mismatch");
        check(Arrays.equals(jpeg,feed(a,packets(jpeg,4,300))),"recover after bad frames");
        Random random=new Random(501);
        for(int i=0;i<20000;i++){byte[] p=new byte[random.nextInt(300)];random.nextBytes(p);check(a.accept(p,p.length)==null,"malformed input");}
        // Exercise bounded assembly with a plausible but unreasonably large frame.
        byte[] big=new byte[65000];big[0]=0x55;big[1]=(byte)0xaa;big[2]=7;big[28]=(byte)255;big[29]=(byte)216;put(big,8,big.length);
        a.accept(big,big.length);big[28]=1;big[29]=1;for(int i=0;i<100;i++)check(a.accept(big,big.length)==null,"frame allocation cap");
        check(Arrays.equals(jpeg,feed(a,packets(jpeg,8,300))),"recovery after frame cap");
        try(DatagramSocket mock=new DatagramSocket(0,InetAddress.getLoopbackAddress())){
            mock.setSoTimeout(3000);CountDownLatch received=new CountDownLatch(1);AtomicReference<byte[]> decoded=new AtomicReference<>();
            CameraStream stream=new CameraStream(InetAddress.getLoopbackAddress(),mock.getLocalPort(),null,new CameraStream.Listener(){
                public void frame(byte[] b){decoded.set(b);received.countDown();}public void status(String s){}
            });Thread thread=new Thread(stream);thread.setDaemon(true);thread.start();
            byte[] command=new byte[16];DatagramPacket request=new DatagramPacket(command,command.length);mock.receive(request);
            check(request.getLength()==2 && command[0]==0x20 && command[1]==0x46,"UDP start command");
            for(byte[] p:packets(jpeg,9,300))mock.send(new DatagramPacket(p,p.length,request.getAddress(),request.getPort()));
            check(received.await(3,TimeUnit.SECONDS),"UDP frame callback");check(Arrays.equals(jpeg,decoded.get()),"UDP JPEG unchanged");
            stream.stop();request.setLength(command.length);mock.receive(request);
            check(request.getLength()==2 && command[1]==0x37,"UDP stop command");thread.join(2000);check(!thread.isAlive(),"receiver exits");
        }
        System.out.println("PASS: "+checks+" checks including real JPEG, UDP simulation, malformed packets, loss, recovery, bounds and shutdown.");
    }
}
