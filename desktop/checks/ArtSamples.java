// Original procedural sleeves and instrumental test tracks, generated outside the library.
import java.awt.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.nio.file.*;
import java.util.Random;
import static java.lang.Math.*;
import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.tag.FieldKey;
import org.jaudiotagger.tag.images.ArtworkFactory;

class ArtSamples {
    static final int N=720;
    static int mix(int a,int b,double t){
        t=min(1,max(0,t));
        int col=0;
        for(int shift=0;shift<=16;shift+=8)
            col|=(int)(((a>>shift)&255)*(1-t)+((b>>shift)&255)*t)<<shift;
        return col;
    }
    static BufferedImage sleeve(boolean sea){
        var image=new BufferedImage(N,N,BufferedImage.TYPE_INT_RGB);
        Random random=new Random(32);
        for(int y=0;y<N;y++) for(int x=0;x<N;x++){
            double u=x/(double)N,v=y/(double)N;
            int col;
            if(!sea){
                col=mix(0x823536,0xffb469,v*1.6);
                if(hypot(u-.63,v-.415)<.213) col=mix(0xffedb6,0xffbd61,v);
                for(int i=0;i<6;i++){
                    double z=.47+.09*i+.075*sin(5*u+i*2)+.021*cos(14*u+i*3)+.009*cos(30*u+i)+.002*sin(120*u);
                    if(v>z) col=mix(0xd6603f,0x271727,i/5.0);
                }
            } else {
                col=mix(0x041824,0x137777,.4+.56*cos(4*u+2*v));
                double r=hypot(u-.48,v-.48);
                if(r<.32) col=mix(0xadf2d7,0x107583,v*1.7);
                for(int i=0;i<52;i++){
                    double z=.45+.009*i+.07*sin(6*u+i*.05)+.033*cos(9*u+i*.1);
                    if(v>z) col=mix(0x176b7a,0x071d36,i/45.);
                    if(abs(v-z)<.0013) col=mix(0xb1e7d5,0x114659,i/50.);
                }
            }
            double noise=random.nextGaussian()*.065;
            image.setRGB(x,y,mix(col,noise>0?0xffffff:0,abs(noise)));
        }
        Graphics2D g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(255,244,213));
        g.setFont(new Font("Serif",Font.PLAIN,51));
        g.drawString(sea?"Tidal Atlas":"Amber Hills",42,85);
        g.setFont(new Font("SansSerif",Font.PLAIN,17));
        g.drawString(sea?"02    /    S O U N D I N G S":"01    /    A F T E R G L O W",45,122);
        g.dispose();
        return image;
    }
    public static void main(String[] args) throws Exception {
        Path dir=Path.of(args[0]);
        Files.createDirectory(dir);
        for(String kind:new String[]{"short","missing","broken","local"}) {
            int duration=kind.equals("short")?1:12;
            int exit=new ProcessBuilder(args[1],"-loglevel","error","-n","-f","lavfi","-i",
                "sine=frequency=330:sample_rate=44100:duration="+duration,"-af","volume=0.03",
                "-ac","2","-c:a","pcm_s16le",dir.resolve(kind+".wav").toString()).inheritIO().start().waitFor();
            if(exit!=0) throw new Exception("sample");
        }
        Files.writeString(dir.resolve("broken.png"),"invalid");
        ImageIO.write(sleeve(true),"png",dir.resolve("local.png").toFile());
        for(int k=0;k<3;k++){
            boolean sea=k==1;
            Path art=dir.resolve("sleeve"+k+".png");
            ImageIO.write(sleeve(sea),"png",art.toFile());
            String name=new String[]{"amber.mp3","tide.flac","center.ogg"}[k];
            Path file=dir.resolve(name);
            var proc=new ProcessBuilder(args[1],"-loglevel","error","-f","s16le","-ar","44100","-ac","1","-i","-",
                "-c:a",new String[]{"libmp3lame","flac","libvorbis"}[k],file.toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
            try(var stream=new java.io.BufferedOutputStream(proc.getOutputStream())){
                int[] notes={0,7,12,16,14,7,4,12,5,12,9,17,16,12,7,2};
                for(int i=0;i<44100*40;i++){
                    double t=i/44100.,beat=sea?.4:.5;
                    int b=(int)(t/beat);
                    double amp=0;
                    for(int j=max(0,b-4);j<=b;j++){
                        double dt=t-j*beat, f=(196+k*12)*pow(2,notes[j%16]/12.);
                        amp+=(sin(2*PI*f*dt)+.17*sin(4*PI*f*dt))*exp(-3*dt)*min(1,dt*100);
                    }
                    int pcm=(int)(amp*780*min(1,40-t));
                    stream.write(pcm); stream.write(pcm>>8);
                }
            }
            if(proc.waitFor()!=0) throw new Exception("encode");
            var audio=AudioFileIO.read(file.toFile());
            var tag=audio.getTagOrCreateAndSetDefault();
            tag.setField(FieldKey.TITLE,new String[]{"落日来信","Where the Ocean Keeps the Light — 沿着潮汐回到那年夏天","Amber Hills"}[k]);
            tag.setField(FieldKey.ARTIST,sea?"Aster Vale":"林野");
            tag.setField(FieldKey.ALBUM,sea?"Tidal Atlas":"山间余晖");
            tag.setField(ArtworkFactory.createArtworkFromFile(art.toFile()));
            AudioFileIO.write(audio);
            if(k==2) continue;
            String[] lines=sea?new String[]{"Count the islands in the rain","One more wave before the dawn","The tide is turning","Let the shoreline drift away","We follow the sound","A little further out to sea","And all the stars come down","To rest upon the water"}:
                new String[]{"风经过山谷","暮色落在你的肩头","沿着黄昏的河流","我把晚霞折成信","写给远方的你","等第一颗星亮起","我们再慢慢走","走到天色透明","在山的另一边","还有一场温柔的日落"};
            StringBuilder lrc=new StringBuilder();
            for(int i=0;i<20;i++) lrc.append(String.format("[00:%02d.00]%s%n",i*2,lines[i%lines.length]));
            Files.writeString(dir.resolve(sea?"tide.lrc":"amber.lrc"),lrc);
        }
    }
}
