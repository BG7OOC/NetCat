import java.io.File;
public class Launcher{
 public static void main(String[] args)throws Exception{
  File dir=new File(Launcher.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParentFile();
  System.setProperty("netcat.dir",(new File(dir,"demo.pcapng").exists()?dir:dir.getParentFile()).getAbsolutePath());
  NetCat.main(args);
 }
}
