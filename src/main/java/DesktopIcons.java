import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;

// Read icon metadata only. Desktop Exec entries are never executed.
final class DesktopIcons {
 static BufferedImage find(String executable){
  if(!PlatformOS.unix()||PlatformOS.mac())return null;
  String base=new File(executable).getName();
  if(base.isEmpty())return null;
  List<Path> roots=new ArrayList<>();
  String home=System.getProperty("user.home");
  roots.add(Path.of(home,".local/share/applications"));
  roots.add(Path.of("/usr/share/applications"));
  for(Path root:roots){
   if(!Files.isDirectory(root))continue;
   try(var files=Files.list(root)){
    for(Path f:files.filter(p->p.toString().endsWith(".desktop")).limit(5000).toList()){
     String exec="",icon="";boolean entry=false;
     for(String line:Files.readAllLines(f)){
      if(line.startsWith("[")){entry=line.equals("[Desktop Entry]");continue;}
      if(!entry)continue;
      if(line.startsWith("Exec="))exec=line.substring(5).strip();
      if(line.startsWith("Icon="))icon=line.substring(5).strip();
     }
     String first=exec.startsWith("\"")?exec.substring(1).split("\"",2)[0]:exec.split("\\s+",2)[0];
     if(!new File(first).getName().equals(base)||icon.isEmpty())continue;
     List<Path> candidates=new ArrayList<>();
     if(icon.startsWith("/"))candidates.add(Path.of(icon));
     else if(icon.matches("[a-zA-Z0-9_.-]+")){
      for(String dir:List.of("/usr/share/icons/hicolor/48x48/apps","/usr/share/icons/hicolor/32x32/apps","/usr/share/pixmaps",home+"/.local/share/icons"))
       candidates.add(Path.of(dir,icon.endsWith(".png")?icon:icon+".png"));
     }
     for(Path p:candidates)try{
      if(Files.isRegularFile(p)&&Files.size(p)<4*1024*1024){
       BufferedImage image=ImageIO.read(p.toFile());if(image!=null)return image;
      }
     }catch(IOException ignored){}
    }
   }catch(IOException|RuntimeException ignored){}
  }
  return null;
 }
}
