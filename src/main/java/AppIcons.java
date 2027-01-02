import javafx.application.Platform;
import javafx.scene.image.*;
import javax.swing.filechooser.FileSystemView;
import java.awt.image.BufferedImage;
import java.util.*;
import java.io.File;

// Only paths returned by ProcessHandle for live local processes, never filenames from packets.
final class AppIcons {
 private final Map<String,Image> cache=new LinkedHashMap<>(){
  protected boolean removeEldestEntry(Map.Entry<String,Image> e){return size()>180;}
 };
 private final Set<String> loading=new HashSet<>();
 static BufferedImage draw(javax.swing.Icon icon){
  int w=icon.getIconWidth(),h=icon.getIconHeight();
  if(w<1||h<1)return null;
  BufferedImage b=new BufferedImage(20,20,BufferedImage.TYPE_INT_ARGB);
  var g=b.createGraphics();
  try{g.scale(20d/w,20d/h);icon.paintIcon(null,g,0,0);}finally{g.dispose();}
  return b;
 }
 Image get(String path,Runnable refresh){
  if(System.getProperty("org.graalvm.nativeimage.imagecode")!=null)return null;
  if(path.isBlank()||!(PlatformOS.windows()?path.matches("^[a-zA-Z]:.*"):path.startsWith("/")))return null;
  if(cache.containsKey(path))return cache.get(path);
  if(loading.add(path)){
   javax.swing.SwingUtilities.invokeLater(()->{
    BufferedImage b=null;
    try{
     File f=new File(path);
     if(PlatformOS.mac()){int app=path.indexOf(".app/");if(app>=0)f=new File(path.substring(0,app+4));}
     b=DesktopIcons.find(path);
     if(b==null&&f.exists())b=draw(FileSystemView.getFileSystemView().getSystemIcon(f));
     if(b!=null&&(b.getWidth()!=20||b.getHeight()!=20))b=draw(new javax.swing.ImageIcon(b));
    }catch(Exception|LinkageError ignored){}
    BufferedImage src=b;
    Platform.runLater(()->{
     loading.remove(path);WritableImage im=null;
     if(src!=null){
      im=new WritableImage(20,20);
      for(int y=0;y<20;y++)for(int x=0;x<20;x++)im.getPixelWriter().setArgb(x,y,src.getRGB(x,y));
     }
     cache.put(path,im);refresh.run();
    });
   });
  }
  return null;
 }
}
