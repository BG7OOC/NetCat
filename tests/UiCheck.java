import javafx.application.Platform;
import javafx.stage.Stage;
import java.util.*;
import java.io.*;
class UiCheck{
 public static void main(String[] a)throws Exception{
  List<Packet> packets=new ArrayList<>();
  try(var f=new FileInputStream("demo.pcapng")){Packet.parse(f,packets::add);}
  Platform.startup(()->{
   try{
    var n=new NetCat();n.start(new Stage());n.ticks.stop();
    n.live=true;n.lock(true);n.pending.addAll(packets);n.drain();assert n.all.size()==5;
    n.search.setText("异常");assert n.view.size()==3;
    n.mark(packets.get(1));n.search.setText("标记");assert n.view.size()==1;
    n.isolate(packets.get(1));assert n.view.size()==2;
    n.resetFilter();n.togglePause();n.pending.addAll(packets);n.drain();assert n.held.size()==5&&n.all.size()==5;
    n.togglePause();assert n.all.size()==10;
    n.clearRows();assert n.detail.getText().isEmpty()&&n.view.isEmpty()&&n.live&&n.marks.isEmpty();
    n.pending.addAll(packets);n.drain();assert n.view.size()==5;
    n.work.settings();n.work.pairs();n.work.clip();n.work.dashboard();n.work.lab();n.inspect();n.help();n.showRequest();System.out.println("FX OK");System.exit(0);
   }catch(Throwable t){t.printStackTrace();System.exit(1);}
  });
 }
}
