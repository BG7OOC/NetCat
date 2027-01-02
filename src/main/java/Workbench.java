import javafx.application.Platform;
import javafx.stage.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.geometry.*;
import javafx.animation.*;
import javafx.util.Duration;
import java.io.*;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

final class Workbench {
 final NetCat ui;
 final Properties prefs=new Properties();
 final Path layout=Path.of(System.getProperty("user.home"),".netcat","display.properties");
 Workbench(NetCat ui){this.ui=ui;}
 Button btn(String label,Runnable action){return ui.btn(label,action);}
 Stage show(String title,int width,int height,Node... items){
  Stage dialog=new Stage();dialog.setTitle("NetCat   /   "+title);dialog.initOwner(ui.window);
  VBox box=new VBox(12,items);box.setPadding(new Insets(18));
  Scene scene=new Scene(box,width,height);scene.getStylesheets().addAll(ui.window.getScene().getStylesheets());
  dialog.setScene(scene);dialog.show();return dialog;
 }
 TextArea readOnly(){
  TextArea a=new TextArea();a.setEditable(false);a.setWrapText(true);VBox.setVgrow(a,Priority.ALWAYS);return a;
 }
 void lab(){
  ChoiceBox<String> mode=new ChoiceBox<>();mode.getItems().addAll("TCP","UDP");mode.setValue("TCP");
  ChoiceBox<String> format=new ChoiceBox<>();format.getItems().addAll("UTF-8","HEX");format.setValue("UTF-8");
  TextField port=new TextField("0");port.setPrefColumnCount(6);
  TextArea input=new TextArea("Hello NetCat");input.setWrapText(true);input.setPrefRowCount(5);
  TextArea output=readOnly();Label status=new Label("内置回显无需先打开网卡，发送仅限 127.0.0.1。");
  Button send=new Button("发送一次");send.setId("primary");
  Button preview=btn("预览字节",()->{
   try{byte[] data=LocalLab.encode(input.getText(),format.getValue().equals("HEX"));
    output.setText(data.length+" B\n"+HexFormat.ofDelimiter(" ").formatHex(data));
   }catch(Exception e){status.setText("内容无效，HEX 请使用成对的十六进制数字。");}
  });
  send.setOnAction(e->{
   try{
    int n=Integer.parseInt(port.getText().strip());if(n<0||n>65535)throw new IllegalArgumentException();
    boolean udp=mode.getValue().equals("UDP");byte[] b=LocalLab.encode(input.getText(),format.getValue().equals("HEX"));
    send.setDisable(true);output.clear();status.setText("等待本机响应…");
    Thread.startVirtualThread(()->{
     try{
      var result=LocalLab.send(udp,n,b);
      Platform.runLater(()->{
       status.setText((udp?"UDP":"TCP")+"   127.0.0.1:"+result.port()+"    发送 "+b.length+" B    收到 "+result.reply().length+" B    "+result.millis()+" ms");
       output.setText(new String(result.reply(),StandardCharsets.UTF_8)+"\n\nHEX\n"+HexFormat.ofDelimiter(" ").formatHex(result.reply()));
      });
     }catch(Exception err){Platform.runLater(()->status.setText("发送或等待响应失败  "+err));}
     finally{Platform.runLater(()->send.setDisable(false));}
    });
   }catch(Exception err){status.setText("端口 0–65535，内容 1–8192 字节，HEX 必须成对。");}
  });
  show("本机发包",700,550,new Label("端口 0 使用内置回显，其他端口请填写自己控制的本机测试服务。"),
    new HBox(10,mode,new Label("127.0.0.1"),port,format),input,new HBox(10,send,preview,
    btn("清空",()->{input.clear();output.clear();})),status,output,new Label("TCP 显示首批返回数据，UDP 显示一个数据报。最多 8192 字节。"));
 }
 void clip(){
  if(ui.view.isEmpty()){ui.state.setText("请先打开文件或采集数据，再截取当前筛选结果。");return;}
  List<Packet> snapshot=List.copyOf(ui.view);Set<Integer> marked=Set.copyOf(ui.marks);
  TextField min=new TextField(""+snapshot.getFirst().id),max=new TextField(""+snapshot.getLast().id);
  min.setPrefColumnCount(7);max.setPrefColumnCount(7);
  var only=new CheckBox("仅已标记");var status=new Label();
  List<Packet> chosen=new ArrayList<>();
  Button save=new Button("另存 PCAPNG");save.setId("primary");
  Runnable update=()->{
   chosen.clear();
   try{int left=Integer.parseInt(min.getText()),right=Integer.parseInt(max.getText());
    for(var p:snapshot)if(p.id>=left&&p.id<=right&&(!only.isSelected()||marked.contains(p.id)))chosen.add(p);
    status.setText("将截取 "+chosen.size()+" 包    "+chosen.stream().mapToLong(p->p.data.length).sum()+" B");
   }catch(Exception e){status.setText("请填写有效的包序号");}
   save.setDisable(chosen.isEmpty());
  };
  min.textProperty().addListener(o->update.run());max.textProperty().addListener(o->update.run());only.setOnAction(e->update.run());update.run();
  Stage dialog=show("截取报文",550,255,new Label("以打开窗口时的筛选结果为准，按原始序号截取。"),new HBox(8,new Label("从"),min,new Label("至"),max,only),status,
   new Label("原始字节可能包含隐私数据。截取不会中断采集或修改网络通信。"),save);
  save.setOnAction(e->{
   var picker=new FileChooser();picker.setInitialFileName("clip.pcapng");File f=picker.showSaveDialog(dialog);if(f==null)return;
   var rows=List.copyOf(chosen);dialog.close();
   Thread.startVirtualThread(()->{try(var out=new BufferedOutputStream(Files.newOutputStream(f.toPath()))){
    WriterNG.write(out,rows);Platform.runLater(()->ui.state.setText("已保存 "+rows.size()+" 包   "+f));
   }catch(IOException err){Platform.runLater(()->ui.state.setText(err.toString()));}});
  });
 }
 void pairs(){
  var rows=List.copyOf(ui.view);var list=new ListView<String>();var pairs=Transactions.match(rows);
  for(var p:pairs)list.getItems().add(Transactions.describe(p));
  list.setPlaceholder(new Label("没有请求。尝试打开异常练习，或清除筛选。"));VBox.setVgrow(list,Priority.ALWAYS);
  TextArea data=readOnly();data.setPrefRowCount(7);
  list.getSelectionModel().selectedIndexProperty().addListener((o,a,index)->{
   if(index.intValue()<0)return;var pair=pairs.get(index.intValue());Packet p=pair.request(),q=pair.reply();
   data.setText(p.endpoint(true)+" → "+p.endpoint(false)+"\n"+p.info+"\n"+(q==null?"当前结果中尚未找到匹配响应":q.info+"\n"+Insights.explain(q)));
  });list.getSelectionModel().selectFirst();
  show("请求与响应",800,560,new Label("当前筛选快照   ·   DNS 按事务 ID，明文 HTTP 按会话顺序估算。耗时从请求首包算起。"),list,data,
    btn("定位请求",()->{int i=list.getSelectionModel().getSelectedIndex();if(i>=0){var p=pairs.get(i).request();if(ui.view.contains(p)){ui.table.getSelectionModel().select(p);ui.table.scrollTo(p);ui.window.toFront();}}}));
 }
 int setting(String key,int fallback,int lo,int hi){
  try{return Math.clamp(Integer.parseInt(prefs.getProperty(key)),lo,hi);}catch(Exception e){return fallback;}
 }
 void restore(){
  try(var in=Files.newInputStream(layout)){prefs.load(in);}catch(Exception ignored){}
  ui.table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
  apply();
  for(var c:ui.table.getColumns()){
   String key=c.getText();double def=c.getPrefWidth();
   c.setPrefWidth(setting("width"+key,(int)def,45,1500));c.setVisible(!"false".equals(prefs.getProperty("show"+key)));
  }
  if(ui.table.getVisibleLeafColumns().isEmpty())ui.table.getColumns().getFirst().setVisible(true);
  List<TableColumn<Packet,?>> order=new ArrayList<>(ui.table.getColumns());
  order.sort(Comparator.comparingInt(c->setting("order"+c.getText(),99,0,99)));ui.table.getColumns().setAll(order);
 }
 void apply(){
  ui.table.setFixedCellSize(setting("height",34,24,60));ui.table.setStyle("-fx-font-size:"+setting("font",13,10,24)+"px;");
 }
 void persist(){
  int i=0;
  for(var c:ui.table.getColumns()){
   String k=c.getText();prefs.setProperty("show"+k,""+c.isVisible());prefs.setProperty("order"+k,""+i++);
   prefs.setProperty("width"+k,""+(int)c.getWidth());
  }
  try{Files.createDirectories(layout.getParent());try(var out=Files.newOutputStream(layout)){prefs.store(out,"NetCat");}}
  catch(Exception e){ui.state.setText("布局保存失败 "+e.getMessage());}
 }
 void settings(){
  var height=new Slider(24,60,ui.table.getFixedCellSize());var font=new Slider(10,24,setting("font",13,10,24));Label values=new Label();
  Runnable update=()->{prefs.setProperty("height",""+(int)height.getValue());prefs.setProperty("font",""+(int)font.getValue());apply();values.setText("行高 "+(int)height.getValue()+" px     字号 "+(int)font.getValue()+" px");};
  height.valueProperty().addListener(o->update.run());font.valueProperty().addListener(o->update.run());update.run();
  var columns=new FlowPane(12,12);
  for(var col:ui.table.getColumns()){
   CheckBox check=new CheckBox(col.getText());check.setSelected(col.isVisible());
   check.setOnAction(e->{if(!check.isSelected()&&ui.table.getVisibleLeafColumns().size()==1){check.setSelected(true);return;}col.setVisible(check.isSelected());});columns.getChildren().add(check);
  }
  var presets=new HBox(10,btn("紧凑",()->{height.setValue(27);font.setValue(12);}),btn("标准",()->{height.setValue(34);font.setValue(13);}),btn("宽松",()->{height.setValue(46);font.setValue(16);}));
  Stage s=show("显示设置",520,385,presets,values,new Label("行高"),height,new Label("字号"),font,new Label("可见列   ·   在主表拖动列头或边界调整顺序和宽度"),columns);
  s.setOnHidden(e->persist());
 }
 void dashboard(){
  var text=readOnly();Label summary=new Label();var graph=new StackPane();
  Stage d=show("实时流量与程序",780,540,summary,graph,text);
  Runnable refresh=()->{
   List<Packet> rows=List.copyOf(ui.view);long end=ui.live?System.currentTimeMillis():rows.stream().mapToLong(p->p.ms).max().orElse(0);
   List<Packet> recent=new ArrayList<>();long sent=0,received=0,bytes=0;int count=0;
   for(var p:rows){if(p.ms>end-60000)recent.add(p);if(p.ms>end-1000){count++;bytes+=p.len;if(p.owner.direction().endsWith("发出"))sent+=p.len;if(p.owner.direction().endsWith("接收"))received+=p.len;}}
   summary.setText("末秒   "+count+" 包    "+bytes+" B   ·   已识别上行 "+sent+" B    下行 "+received+" B");
   graph.getChildren().setAll(ui.graph(recent));double y=text.getScrollTop();text.setText(Insights.report(recent,false));text.setScrollTop(y);
  };
  Timeline timer=new Timeline(new KeyFrame(Duration.seconds(1),e->refresh.run()));timer.setCycleCount(Animation.INDEFINITE);
  d.setOnHidden(e->timer.stop());refresh.run();timer.play();
 }
}
