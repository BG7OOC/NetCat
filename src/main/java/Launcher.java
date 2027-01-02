import java.io.File;
public class Launcher{
 public static void main(String[] args)throws Exception{
  if(System.getProperty("org.graalvm.nativeimage.imagecode")!=null){NetCat.main(args);return;}
  File dir=new File(Launcher.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParentFile();
  System.setProperty("netcat.dir",(new File(dir,"demo.pcapng").exists()?dir:dir.getParentFile()).getAbsolutePath());
  NetCat.main(args);
 }
}
