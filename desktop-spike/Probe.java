import java.nio.file.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import javax.sound.sampled.*;
import org.lwjgl.opengl.GL;
import static org.lwjgl.opengl.GL32C.*;
import static org.lwjgl.glfw.GLFW.*;

public class Probe {
    static final Path UI = Path.of("modern/src/main/resources/assets/dangomusic/shaders/ui");
    static final int W = 400, H = 240;

    public static void main(String[] args) throws Exception {
        if (args[0].equals("audio")) {
            var fmt = new AudioFormat(44100, 16, 1, true, false);
            try (var line = AudioSystem.getSourceDataLine(fmt)) {
                line.open(fmt);
                line.start();
                byte[] pcm = new byte[8820];
                for (int i=0; i<4410; i++) {
                    int v = (int)(450 * Math.sin(i*2*Math.PI*440/44100) * Math.sin(Math.PI*i/4410));
                    pcm[i*2]=(byte)v;
                    pcm[i*2+1]=(byte)(v>>8);
                }
                if (line.write(pcm,0,pcm.length)!=pcm.length) throw new AssertionError("short write");
                line.drain();
                System.out.println("PCM drain PASS " + fmt);
            }
            return;
        }
        if (!glfwInit()) throw new IllegalStateException("GLFW init failed");
        long win=0;
        try {
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,2);
            glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
            win=glfwCreateWindow(W,H,"miumiu / Phase 00 shader test",0,0);
            if(win==0) throw new IllegalStateException("GLFW window failed");
            glfwMakeContextCurrent(win);
            GL.createCapabilities();
            System.out.println(glGetString(GL_RENDERER)+" / "+glGetString(GL_VERSION));
            for(String name : new String[]{"shape","glass","glass_blur"}) {
                int p=glCreateProgram();
                try {
                    attach(p,name.equals("glass_blur") ? "../quad.vert" : name+".vert",GL_VERTEX_SHADER);
                    attach(p,name+".frag",GL_FRAGMENT_SHADER);
                    glLinkProgram(p);
                    if(glGetProgrami(p,GL_LINK_STATUS)==0) throw new Exception(glGetProgramInfoLog(p));
                    System.out.println(name+" linked PASS");
                    if(name.equals("shape")) draw(p,Path.of(args[1]));
                } finally { glUseProgram(0); glDeleteProgram(p); }
            }
            glfwSwapBuffers(win);
            for(int i=0;i<20;i++) glfwWaitEventsTimeout(.04);
        } finally {
            if(win!=0) glfwDestroyWindow(win);
            glfwTerminate();
        }
    }

    static void attach(int p,String file,int type) throws Exception {
        int s=glCreateShader(type);
        try {
            glShaderSource(s,Files.readString(UI.resolve(file)));
            glCompileShader(s);
            if(glGetShaderi(s,GL_COMPILE_STATUS)==0) throw new Exception(file+glGetShaderInfoLog(s));
            glAttachShader(p,s);
        } finally { glDeleteShader(s); }
    }

    static void draw(int p,Path file) throws Exception {
        int vao=glGenVertexArrays(), buf=glGenBuffers();
        try {
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER,buf);
            glBufferData(GL_ARRAY_BUFFER,new float[]{0,0,W,0,0,H,W,H},GL_STATIC_DRAW);
            int a=glGetAttribLocation(p,"a_Pos");
            glEnableVertexAttribArray(a);
            glVertexAttribPointer(a,2,GL_FLOAT,false,0,0L);
            glViewport(0,0,W,H);
            glClearColor(.07f,.08f,.13f,1);
            glClear(GL_COLOR_BUFFER_BIT);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA);
            glUseProgram(p);
            glUniformMatrix4fv(glGetUniformLocation(p,"u_Transform"),false,
                new float[]{1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1});
            glUniform2f(glGetUniformLocation(p,"u_ScreenSize"),W,H);
            glUniform4f(glGetUniformLocation(p,"u_Bounds"),72,64,256,112);
            glUniform4f(glGetUniformLocation(p,"u_FillColor"),.8f,.65f,1,1);
            glUniform1f(glGetUniformLocation(p,"u_Opacity"),1);
            glUniform1f(glGetUniformLocation(p,"u_Radius"),48);
            glDrawArrays(GL_TRIANGLE_STRIP,0,4);
            int[] pixels=new int[W*H];
            glReadPixels(0,0,W,H,GL_BGRA,GL_UNSIGNED_BYTE,pixels);
            if(glGetError()!=0 || (pixels[120*W+200]&255)<240 || (pixels[0]&255)>60)
                throw new AssertionError("framebuffer mismatch");
            var img=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);
            img.setRGB(0,0,W,H,pixels,W*(H-1),-W);
            ImageIO.write(img,"png",file.toFile());
            System.out.println("shape readback PASS");
        } finally { glDeleteBuffers(buf); glDeleteVertexArrays(vao); }
    }
}
