import com.sun.jna.Platform;
import java.io.*;

final class PlatformOS {
 static boolean windows(){return Platform.isWindows();}
 static boolean mac(){return Platform.isMac();}
 static boolean unix(){return Platform.isLinux()||mac();}
 static String privilege(){return windows()?"以管理员身份运行":"使用具有抓包权限的账户运行，详见 README";}
 static String name(){return windows()?"Windows":mac()?"macOS":Platform.isLinux()?"Linux":"当前系统";}
 static String pcapLibrary(){return mac()?"pcap": "pcap";}
}
