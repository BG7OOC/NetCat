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
  if(path.isBlank()||!path.matches("^[a-zA-Z]:.*"))return null;
  if(cache.containsKey(path))return cache.get(path);
  if(loading.add(path)){
   javax.swing.SwingUtilities.invokeLater(()->{
    BufferedImage b=null;
    try{
     File f=new File(path);
     if(f.isFile())b=draw(FileSystemView.getFileSystemView().getSystemIcon(f));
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
