import miumiu.*;
import miumiu.audio.*;
import java.nio.file.*;
import java.util.List;
import org.lwjgl.opengl.GL;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.glfw.Callbacks.glfwFreeCallbacks;

// Two test-owned windows. Do not rely on whichever external application is foreground.
class FocusCheck {
    public static void main(String[] args) throws Exception {
        Path root=Files.createTempDirectory("miumiu-focus-");
        if(!glfwInit()) throw new IllegalStateException();
        long main=0,other=0;
        try (var player=new PlaybackController()) {
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,2);
            glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
            main=glfwCreateWindow(640,400,"miumiu",0,0);
            glfwMakeContextCurrent(main);
            GL.createCapabilities();
            var host=new DesktopPlatform(main,player,root);
            host.setTesting(true);
            try(var gpu=new Gpu()) {
                gpu.init();
                var renderer=new Renderer(gpu,1280,800);
                var shell=host.getShell();
                shell.install();
                shell.set("island",true);
                other=glfwCreateWindow(320,180,"miumiu focus test",0,0);
                glfwFocusWindow(other);
                glfwPollEvents();
                if(glfwGetWindowAttrib(other,GLFW_FOCUSED)==0) throw new AssertionError("no reference focus");
                shell.request(Action.TRAY);
                shell.pump(renderer);
                if(!shell.getHidden()) throw new AssertionError("tray unavailable");
                player.volume(.01f);
                player.open(List.of(Path.of(args[0])));
                boolean sent=false;
                double start=glfwGetTime();
                while(glfwGetTime()-start<4) {
                    glfwWaitEventsTimeout(.02);
                    if(glfwGetWindowAttrib(other,GLFW_FOCUSED)==0) throw new AssertionError("reference lost focus");
                    var s=player.getState();
                    if(!sent && s.getStatus()==Status.PLAYING) {
                        shell.getMedia().update(s,new Artwork(s.getTrack(),0,null,0));
                        sent=true;
                    }
                }
                if(!sent) throw new AssertionError("no playback");
                System.out.println("PASS focus retained by reference window");
            } finally { host.shutdown(); }
        } finally {
            if(other!=0) glfwDestroyWindow(other);
            if(main!=0) { glfwFreeCallbacks(main); glfwDestroyWindow(main); }
            glfwTerminate();
            Files.deleteIfExists(root.resolve("desktop.properties"));
            Files.delete(root);
        }
    }
}
