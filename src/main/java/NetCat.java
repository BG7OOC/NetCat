import javafx.application.*;
import javafx.stage.*;
import javafx.scene.*;
import javafx.scene.layout.*;
import javafx.scene.control.*;
import javafx.geometry.*;
import javafx.collections.*;
import javafx.collections.transformation.*;
import javafx.beans.property.*;
import javafx.animation.*;
import javafx.util.Duration;
import java.util.*;
import java.util.function.*;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.*;

public class NetCat extends Application {
 final Workbench work=new Workbench(this);
 Stage window;
 TableView<Packet> table=new TableView<>();
 ObservableList<Packet> all=FXCollections.observableArrayList();
 FilteredList<Packet> view=new FilteredList<>(all);
 TextField search=new TextField();
 TextArea detail=new TextArea(),hex=new TextArea();
 Label stats=new Label(),state=new Label("打开本地文件，或选择网卡开始采集");
 Button start,open,stop,demo;
 MenuButton exports=new MenuButton("导出");
 SplitPane main; SplitPane bottom;
 Capture capture;
 volatile boolean cancelled;
 boolean busy;
 BlockingQueue<Packet> pending=new ArrayBlockingQueue<>(2048);
 Timeline ticks;
 Button btn(String text,Runnable action){Button b=new Button(text);b.setOnAction(e->action.run());return b;}
 void column(String name,int width,Function<Packet,Object> get){
  TableColumn<Packet,Object> col=new TableColumn<>(name);col.setPrefWidth(width);
  col.setCellValueFactory(v->new ReadOnlyObjectWrapper<>(get.apply(v.getValue())));table.getColumns().add(col);
 }
 public void start(Stage stage){
  window=stage;
  start=btn("▶  开始抓包",this::choose);start.setId("primary");
  stop=btn("停止",this::cancel);stop.setDisable(true);
  open=btn("打开文件",()->{File f=new FileChooser().showOpenDialog(stage);if(f!=null)load(f,null);});
  demo=btn("异常练习",()->demoFile("demo.pcapng"));
  example=btn("HTTP 请求练习",()->demoFile("http-demo.pcap"));
  pause=btn("暂停显示",this::togglePause);pause.managedProperty().bind(pause.visibleProperty());pause.setVisible(false);
  clear=btn("清屏",this::confirmClear);clear.setTooltip(new Tooltip("Ctrl+L   清空当前列表，保留磁盘文件"));
  follow.setSelected(true);follow.setTooltip(new Tooltip("仅实时采集且未手动排序时跟随最新行"));
  leaveFlow.managedProperty().bind(leaveFlow.visibleProperty());leaveFlow.setVisible(false);
  MenuItem raw=new MenuItem("原始数据  ·  PCAPNG"),save=new MenuItem("列表摘要  ·  CSV");
  raw.setOnAction(e->saveRaw());save.setOnAction(e->export());exports.getItems().addAll(raw,save);
  exports.getItems().add(item("匿名统计  ·  TXT",()->saveStats(List.copyOf(view),window)));exports.setDisable(true);
  Label brand=new Label("NetCat");brand.setId("brand");
  Region space=new Region();HBox.setHgrow(space,Priority.ALWAYS);
  stop.setId("stop");stop.managedProperty().bind(stop.visibleProperty());stop.setVisible(false);
  start.managedProperty().bind(start.visibleProperty());
  MenuButton tools=new MenuButton("工具");
  tools.getItems().addAll(item("请求与响应",work::pairs),item("分析概览",this::inspect),item("IPv6 诊断",this::diagnose),item("显示设置",work::settings),item("帮助",this::help));
  HBox bar=new HBox(8,brand,space,open,btn("流量",work::dashboard),btn("截包",work::clip),btn("本机发包",work::lab),tools,exports,clear,pause,start,stop);bar.setAlignment(Pos.CENTER_LEFT);
  search.setPromptText("程序名、pid:1234、IP、端口或协议");HBox.setHgrow(search,Priority.ALWAYS);
  HBox filters=new HBox(6,search,leaveFlow);filters.setAlignment(Pos.CENTER_LEFT);
  filters.getChildren().add(btn("全部",this::resetFilter));
  for(String s:List.of("DNS","HTTP","TCP","UDP","异常","标记"))filters.getChildren().add(btn(s,()->search.setText(s)));
  MenuButton more=new MenuButton("常用筛选");
  for(String[] pair:new String[][]{{"IPv4","IPv4"},{"IPv6","IPv6"},{"ICMPv6","ICMPv6"},{"IPv6 扩展头","扩展头"},{"本机发出","发出"},{"本机接收","接收"},{"已识别程序","已识别"},{"未识别程序","未识别"},{"明文请求","请求"},{"连接重置","重置"},{"443 端口","port:443"},{"域名解析异常","DNS 异常"},{"HTTP 错误","HTTP 异常"}})
   more.getItems().add(item(pair[0],()->search.setText(pair[1])));
  filters.getChildren().add(more);
  more.getItems().addAll(new SeparatorMenuItem(),item("加载 IPv6 示例",()->demoFile("ipv6-demo.pcapng")));
  search.textProperty().addListener((o,x,q)->{applyFilter();});
  stats.setId("stats");
  column("序号",70,p->p.id);column("本地时间",125,p->p.time);appColumn();column("源地址",207,p->p.endpoint(true));column("目的地址",207,p->p.endpoint(false));
  column("协议",92,p->p.proto);column("字节",75,p->p.len);column("摘要",350,p->(marks.contains(p.id)?"★  ":"")+(p.warn?"!  ":"")+p.info);
  SortedList<Packet> sorted=new SortedList<>(view);sorted.comparatorProperty().bind(table.comparatorProperty());table.setItems(sorted);
  Label intro=new Label("拖入 PCAP / PCAPNG，或先用示例练习，无需管理员权限");
  Label title=new Label("从一个数据包开始");title.setId("welcome");
  var samples=new HBox(10,demo,example);samples.setAlignment(Pos.CENTER);
  example.visibleProperty().bind(demo.visibleProperty());example.managedProperty().bind(example.visibleProperty());
  title.visibleProperty().bind(demo.visibleProperty());title.managedProperty().bind(title.visibleProperty());
  VBox empty=new VBox(14,title,intro,samples);empty.setAlignment(Pos.CENTER);
  table.setPlaceholder(empty);
  empty.setMaxWidth(600);
  stop.visibleProperty().addListener((o,x,active)->{
   if(active)intro.setText("正在等待数据，采集时请在本机使用网络。");
   else if(search.getText().isBlank())intro.setText("拖入 PCAP / PCAPNG，或先用示例练习，无需管理员权限");
  });
  table.setRowFactory(t->{
   TableRow<Packet> row=new TableRow<>();
   ContextMenu menu=new ContextMenu(
    item("只看此程序",()->programFilter(row.getItem(),false)),
    item("只看此 PID",()->programFilter(row.getItem(),true)),
    item("标记 / 取消标记",()->mark(row.getItem())),
    item("只看同一会话",()->isolate(row.getItem())),
    item("按源地址筛选",()->{resetFilter();search.setText("src:"+row.getItem().src);}),
    item("按目的端口筛选",()->{int n=row.getItem().b;if(n>=0){resetFilter();search.setText("port:"+n);}}),
    item("复制摘要",()->{var p=row.getItem();copy(p.endpoint(true)+" → "+p.endpoint(false)+"  "+p.proto+"  "+p.info);}));
   row.contextMenuProperty().bind(javafx.beans.binding.Bindings.when(row.emptyProperty()).then((ContextMenu)null).otherwise(menu));
   row.setOnMouseClicked(e->{if(e.getClickCount()==2&&!row.isEmpty()){t.getSelectionModel().select(row.getItem());showRequest();}});
   return row;
  });
  view.addListener((javafx.collections.ListChangeListener<Packet>)c->exports.setDisable(busy||view.isEmpty()));
  table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
  table.getColumns().get(0).setMaxWidth(74);
  table.getColumns().get(7).setMinWidth(135);
  search.textProperty().addListener((o,x,q)->intro.setText(q.isBlank()?"拖入 PCAP / PCAPNG，或先用示例练习，无需管理员权限":"没有匹配的数据，请调整筛选条件"));
  demo.managedProperty().bind(demo.visibleProperty());demo.visibleProperty().bind(javafx.beans.binding.Bindings.isEmpty(all));
  table.getSelectionModel().selectedItemProperty().addListener((o,x,p)->showPacket(p));
  for(var area:List.of(detail,hex)){area.setEditable(false);area.setMinWidth(120);}
  detail.setWrapText(true);hex.setId("hex");
  Button request=btn("查看请求",this::showRequest);
  request.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
  Button markBtn=btn("标记",()->{var p=table.getSelectionModel().getSelectedItem();if(p!=null)mark(p);});
  Button same=btn("同会话",()->{var p=table.getSelectionModel().getSelectedItem();if(p!=null)isolate(p);});
  VBox details=new VBox(5,new HBox(6,request,markBtn,same),detail);VBox.setVgrow(detail,Priority.ALWAYS);
  bottom=new SplitPane(details,hex);bottom.setDividerPositions(.36);
  main=new SplitPane(table);main.setOrientation(Orientation.VERTICAL);
  VBox.setVgrow(main,Priority.ALWAYS);
  Region gap=new Region();HBox.setHgrow(gap,Priority.ALWAYS);
  HBox numbers=new HBox(10,stats,gap,waiting,follow);numbers.setAlignment(Pos.CENTER_LEFT);stats.setMinWidth(0);
  VBox root=new VBox(11,bar,filters,numbers,main,state);root.setPadding(new Insets(18));
  Scene scene=new Scene(root,1210,770);scene.getStylesheets().add(getClass().getResource("/theme.css").toExternalForm());
  bind(scene,"Ctrl+L",clear::fire);bind(scene,"Ctrl+O",open::fire);bind(scene,"F1",this::help);
  bind(scene,"Ctrl+F",()->{search.requestFocus();search.selectAll();});
  bind(scene,"Ctrl+P",this::togglePause);bind(scene,"Ctrl+B",markBtn::fire);
  scene.setOnDragOver(e->{if(!busy&&e.getDragboard().hasFiles())e.acceptTransferModes(javafx.scene.input.TransferMode.COPY);e.consume();});
  scene.setOnDragDropped(e->{boolean ok=!busy&&e.getDragboard().hasFiles();if(ok)load(e.getDragboard().getFiles().getFirst(),null);e.setDropCompleted(ok);e.consume();});
  work.restore();
  bind(scene,"Ctrl+E",work::clip);bind(scene,"Ctrl+M",work::lab);bind(scene,"Ctrl+J",work::pairs);
  stage.setScene(scene);stage.setMinWidth(960);stage.setMinHeight(530);stage.setTitle("NetCat  3.0");stage.show();
  ticks=new Timeline(new KeyFrame(Duration.millis(250),e->drain()));ticks.setCycleCount(Animation.INDEFINITE);ticks.play();summary();
 }
 final AppIcons appIcons=new AppIcons();
 javafx.scene.Node icon(Owner owner,Runnable refresh){
  var image=appIcons.get(owner.file(),refresh);
  if(image==null){
   var badge=new Label(owner.pid()==0?"·":owner.name().substring(0,1).toUpperCase(Locale.ROOT));
   badge.setStyle("-fx-background-color:#ededed;-fx-background-radius:5;-fx-font-size:11;-fx-text-fill:#555;");
   badge.setAlignment(Pos.CENTER);badge.setMinSize(20,20);badge.setPrefSize(20,20);return badge;
  }
  return new javafx.scene.image.ImageView(image);
 }
 void appColumn(){
  TableColumn<Packet,Owner> app=new TableColumn<>("本机程序");
  app.setCellValueFactory(v->new ReadOnlyObjectWrapper<>(v.getValue().owner));
  app.setComparator(Comparator.comparing(Owner::name,String.CASE_INSENSITIVE_ORDER));
  app.setPrefWidth(176);app.setMinWidth(115);
  app.setCellFactory(c->new TableCell<>(){
   protected void updateItem(Owner owner,boolean empty){
    super.updateItem(owner,empty);setText(null);setGraphic(null);setTooltip(null);
    if(empty||owner==null)return;
    setText(owner.name());setGraphic(icon(owner,table::refresh));setGraphicTextGap(7);
    setTooltip(new Tooltip(owner.label()));
   }
  });
  table.getColumns().add(app);
 }
 void programFilter(Packet p,boolean byPid){
  if(p==null||p.owner.pid()==0){state.setText("此包没有唯一的进程信息");return;}
  resetFilter();search.setText(byPid||p.owner.file().isEmpty()?"pid:"+p.owner.pid():"app:"+p.owner.name().replace(" ","%20"));
 }
 void showRequest(){
  Packet first=table.getSelectionModel().getSelectedItem();if(first==null)return;
  var rows=List.copyOf(all);
  Stage dialog=new Stage();dialog.initOwner(window);dialog.setTitle("NetCat   /   HTTP 请求   #"+first.id);
  Label status=new Label("正在重组请求…");status.setId("stats");
  TextArea parsed=new TextArea(),original=new TextArea();
  for(var area:List.of(parsed,original)){area.setEditable(false);area.setWrapText(true);}
  Tab rawTab=new Tab("原始报文 · 未脱敏",original);rawTab.setDisable(true);
  var tabs=new TabPane(new Tab("请求解析",parsed),rawTab);tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
  VBox.setVgrow(tabs,Priority.ALWAYS);
  Label ownerLine=new Label(first.owner.label());
  ownerLine.setGraphic(icon(first.owner,()->{ownerLine.setGraphic(icon(first.owner,()->{}));table.refresh();}));
  var box=new VBox(10,ownerLine,status,tabs,new Label("仅显示打开窗口时已收到的内容。原文可能含个人信息，分享前请检查。"));
  box.setPadding(new Insets(16));Scene scene=new Scene(box,820,580);
  scene.getStylesheets().add(getClass().getResource("/theme.css").toExternalForm());
  dialog.setScene(scene);dialog.show();
  Thread.startVirtualThread(()->{
   try{
    var result=HttpRequestView.read(rows,first);
    Platform.runLater(()->{
     if(!dialog.isShowing())return;
     status.setText(result.status());parsed.setText(result.parsed());parsed.positionCaret(0);
     rawTab.setDisable(result.original().isEmpty());
     rawTab.setOnSelectionChanged(e->{if(rawTab.isSelected()&&original.getText().isEmpty()){original.setText(result.original());original.positionCaret(0);}});
    });
   }catch(RuntimeException e){Platform.runLater(()->status.setText("请求解析失败，请检查数据完整性。"));}
  });
 }
 void showPacket(Packet p){
  if(p==null){detail.clear();hex.clear();main.getItems().remove(bottom);return;}
  if(!main.getItems().contains(bottom)){main.getItems().add(bottom);main.setDividerPositions(.63);}
  detail.setText(p.owner.label()+"\n\n"+Insights.explain(p)+"\n\n帧 #"+p.id+"   ·   "+p.data.length+" / "+p.len+" B\n\n"+String.join("\n",p.layers)+"\n\n"+p.proto+"   "+p.info+"\n\n"+p.endpoint(true)+"\n→ "+p.endpoint(false));
  StringBuilder out=new StringBuilder();var h=HexFormat.of();
  for(int i=0;i<Math.min(p.data.length,4096);i+=16){
   out.append(h.toHexDigits(i,4)).append("   ");StringBuilder chars=new StringBuilder();
   for(int j=i;j<i+16;j++)if(j<p.data.length){int c=p.u(j);out.append(h.toHexDigits((byte)c)).append(' ');chars.append(c>=32&&c<127?(char)c:'.');}else out.append("   ");
   out.append("  ").append(chars).append('\n');
  }
  if(p.data.length>4096)out.append("仅预览前 4096 字节");hex.setText(out.toString());hex.positionCaret(0);
 }
 void summary(){
  int errors=0;long bytes=0;Map<String,Integer> counts=new TreeMap<>();
  for(Packet p:view){bytes+=p.len;if(p.warn)errors++;counts.merge(p.proto,1,Integer::sum);}
  StringJoiner j=new StringJoiner("     ");counts.forEach((k,v)->j.add(k+" "+v));
  stats.setTooltip(new Tooltip(IPv6.totals(view)));
  stats.setText("显示 "+view.size()+" / "+all.size()+"  包      "+bytes+" B      异常提示 "+errors+"       |       "+j);
 }
 final Set<Integer> marks=new HashSet<>();
 final List<Packet> held=new ArrayList<>();
 final CheckBox follow=new CheckBox("自动滚动");
 Button pause,clear,example;
 String flowKey;
 boolean paused,live;
 final Label waiting=new Label();
 final Button leaveFlow=btn("退出会话",()->{flowKey=null;applyFilter();});
 MenuItem item(String name,Runnable r){MenuItem m=new MenuItem(name);m.setOnAction(e->r.run());return m;}
 void applyFilter(){
  var rule=Insights.filter(search.getText(),marks);
  view.setPredicate(p->rule.test(p)&&(flowKey==null||flowKey.equals(Insights.flow(p))));
  leaveFlow.setVisible(flowKey!=null);summary();
 }
 void resetFilter(){flowKey=null;search.clear();applyFilter();}
 void clearRows(){
  pending.clear();held.clear();marks.clear();table.getSelectionModel().clearSelection();
  all.clear();showPacket(null);resetFilter();waiting.setText("");
 }
 void confirmClear(){
  if(busy&&!live)return;
  if(!all.isEmpty()||!held.isEmpty()){
   Alert a=new Alert(Alert.AlertType.CONFIRMATION,"清空全部数据包、标记和筛选？未保存的数据无法恢复。原文件不受影响。"+(live?"\n后台采集会继续。":""),ButtonType.OK,ButtonType.CANCEL);
   a.initOwner(window);a.setHeaderText("清空当前列表");a.setTitle("NetCat");
   if(a.showAndWait().orElse(ButtonType.CANCEL)!=ButtonType.OK)return;
  }
  clearRows();state.setText(live?"已清屏，仍在采集本机流量":"已清屏，可打开文件或体验示例");
 }
 void togglePause(){
  if(!live)return;paused=!paused;pause.setText(paused?"继续显示":"暂停显示");drain();
 }
 void drain(){
  pending.drainTo(held);
  waiting.setText(paused?"已暂停显示  ·  待显示 "+held.size()+" 包":"");
  if(paused||held.isEmpty())return;
  boolean first=all.isEmpty();all.addAll(held);held.clear();summary();
  if(first&&!view.isEmpty())table.getSelectionModel().selectFirst();
  if(follow.isSelected()&&live&&!view.isEmpty()&&table.getSortOrder().isEmpty())table.scrollTo(view.size()-1);
 }
 void mark(Packet p){
  if(!marks.add(p.id))marks.remove(p.id);
  table.refresh();applyFilter();
 }
 void isolate(Packet p){
  flowKey=Insights.flow(p);search.clear();applyFilter();table.getSelectionModel().select(p);
 }
 void copy(String s){
  var data=new javafx.scene.input.ClipboardContent();data.putString(s);
  javafx.scene.input.Clipboard.getSystemClipboard().setContent(data);state.setText("已复制，请注意地址及域名隐私");
 }
 javafx.scene.canvas.Canvas graph(List<Packet> rows){
  var plot=new javafx.scene.canvas.Canvas(700,106);
  var g=plot.getGraphicsContext2D();g.setFill(javafx.scene.paint.Color.WHITE);g.fillRect(0,0,700,106);
  long[] bins=Insights.series(rows,60);long peak=Arrays.stream(bins).max().orElse(0);
  g.setFill(javafx.scene.paint.Color.web("#424242"));
  g.fillText("包长合计  /  全时段 60 等分       峰值 "+peak+" B",12,18);
  for(int i=0;i<bins.length;i++){
   double h=bins[i]==0?0:Math.max(2,54.0*bins[i]/Math.max(1,peak));
   g.fillRect(11+i*11.3,80-h,9,h);
  }
  if(!rows.isEmpty()){
   g.fillText(rows.stream().min(Comparator.comparingLong(p->p.ms)).get().time,11,99);
   g.fillText(rows.stream().max(Comparator.comparingLong(p->p.ms)).get().time,600,99);
  }
 return plot;
 }
 void inspect(){
  var rows=List.copyOf(view);
  Stage d=new Stage();d.initOwner(window);d.setMinWidth(745);d.setTitle("分析概览  ·  当前筛选快照");
  TextArea body=new TextArea(Insights.report(rows,false));body.setEditable(false);body.setWrapText(true);body.positionCaret(0);
  VBox.setVgrow(body,Priority.ALWAYS);
  Button save=btn("导出匿名统计 TXT",()->saveStats(rows,d));
  var box=new VBox(10,graph(rows),body,new HBox(10,save,btn("返回列表",d::close)));box.setPadding(new Insets(16));
  Scene sc=new Scene(box,750,580);sc.getStylesheets().addAll(window.getScene().getStylesheets());d.setScene(sc);d.show();
 }
 void saveStats(List<Packet> rows,Stage parent){
  var picker=new FileChooser();picker.setInitialFileName("NetCat-summary.txt");var f=picker.showSaveDialog(parent);
  if(f!=null)try{Files.writeString(f.toPath(),Insights.report(rows,true));state.setText("已保存统计报告  "+f);}
  catch(IOException e){state.setText(e.toString());}
 }
 void diagnose(){
  Stage d=new Stage();d.initOwner(window);d.setTitle("IPv6 诊断");
  TextArea report=new TextArea();report.setEditable(false);report.setWrapText(true);VBox.setVgrow(report,Priority.ALWAYS);
  TextField address=new TextField("::1");HBox.setHgrow(address,Priority.ALWAYS);
  Button test=new Button("测试连通性");
  Runnable refresh=()->{try{report.setText(IPv6Check.inventory());}catch(Exception e){report.setText(e.toString());}};
  refresh.run();
  test.setOnAction(e->{
   String target=address.getText().strip();test.setDisable(true);report.setText("正在检测 "+target);
   Thread.startVirtualThread(()->{
    String result;
    try{result=IPv6Check.inventory()+"\n\n"+IPv6Check.ping(target);}
    catch(java.net.UnknownHostException ex){result="无法解析目标，请检查地址或 DNS 设置。";}
    catch(Exception ex){result=ex.getMessage();}
    String out=result;Platform.runLater(()->{report.setText(out);test.setDisable(false);});
   });
  });
  var sample=btn("打开 IPv6 练习",()->{d.close();demoFile("ipv6-demo.pcapng");});sample.setDisable(busy);
  var box=new VBox(12,new Label("默认 ::1 只检查本机协议栈。输入有权测试的域名或 IPv6 地址，可发送两次 Ping。"),
   new HBox(8,address,test),report,new HBox(10,btn("刷新地址",refresh),sample));box.setPadding(new Insets(16));
  var sc=new Scene(box,720,460);sc.getStylesheets().addAll(window.getScene().getStylesheets());d.setScene(sc);d.show();
 }
 void help(){
  Alert a=new Alert(Alert.AlertType.INFORMATION);a.initOwner(window);a.setTitle("使用帮助");a.setHeaderText("第一次用 NetCat");
  a.setContentText("""
  1   先看示例
  选择「异常练习」再点「异常」，选中一行看左下角的解释。双击 HTTP 请求起始行可看参数和正文。

  2   分析自己的网络
  按系统要求取得抓包权限，点「开始抓包」，Windows 可选双栈、IPv6 或 IPv4，Linux 和 macOS 选择网卡，重现问题后停止。仅采集有权分析的通信。HTTPS 正文通常已加密。

  3   缩小范围
  例如 TCP port:443、ip:192.0.2.1、src:192.0.2.1、id:3。空格表示同时满足。右键可标记或只看同一组通信。点「全部」恢复。

  4   找程序
  查看本机程序列，悬停看 PID 和方向。右键可筛选。UDP 按端口推测，离线文件不反查进程。

  5   保存结果
  停止后可导出原始包或列表。两者可能含隐私信息，分享时优先使用匿名统计。

  Ctrl+E 截包   Ctrl+M 本机发包   Ctrl+J 请求与响应
  Ctrl+O 打开   Ctrl+F 搜索   Ctrl+L 清屏
  Ctrl+P 暂停显示   Ctrl+B 标记   F1 帮助
  """);a.getDialogPane().setPrefWidth(520);a.show();
 }
 void demoFile(String name){
  File f=new File(System.getProperty("netcat.dir","."),name);
  if(!f.isFile())try(var in=getClass().getResourceAsStream("/"+name)){
   if(in==null)throw new IOException("缺少演示文件");
   f=File.createTempFile("netcat-",name);f.deleteOnExit();Files.copy(in,f.toPath(),StandardCopyOption.REPLACE_EXISTING);
  }catch(IOException e){state.setText(e.getMessage());return;}
  load(f,null);
 }
 void bind(Scene s,String key,Runnable r){s.getAccelerators().put(javafx.scene.input.KeyCombination.keyCombination(key),r);}
 void lock(boolean value){busy=value;example.setDisable(value);clear.setDisable(value&&!live);pause.setVisible(live);open.setDisable(value);demo.setDisable(value);start.setVisible(!value);stop.setVisible(value);stop.setDisable(!value);exports.setDisable(value||view.isEmpty());}
 void choose(){
  lock(true);state.setText("正在读取网卡…");cancelled=false;
  Thread.startVirtualThread(()->{
   try{
    capture=Capture.connect();
    var options=capture.devices();
    Platform.runLater(()->{
     lock(false);state.setText("就绪");if(cancelled)return;
     if(options.isEmpty()){state.setText("未发现可用网卡，请点击 IPv6 诊断检查系统支持");return;}
     var dialog=new ChoiceDialog<>(options.getFirst(),options);dialog.initOwner(window);dialog.setTitle("选择网卡");dialog.setHeaderText("仅保留所选本机地址的收发流量，抓包需要系统权限。");
     dialog.setResizable(true);dialog.getDialogPane().setPrefWidth(720);dialog.showAndWait().ifPresent(s->load(null,s.name()));
    });
   }catch(Exception | LinkageError ex){Platform.runLater(()->{lock(false);state.setText(ex.toString());});}
  });
 }
 void cancel(){cancelled=true;}
 public void stop(){cancel();work.persist();}
 void load(File file,String nic){
  if(busy)return;
  if(file!=null&&!file.isFile()){state.setText("文件不存在 "+file);return;}
  if(file!=null)try(var in=new DataInputStream(Files.newInputStream(file.toPath()))){
   int magic=in.readInt();
   if(!Set.of(0x0a0d0d0a,0xa1b2c3d4,0xd4c3b2a1,0xa1b23c4d,0x4d3cb2a1).contains(magic)){
    state.setText("未识别此文件，请选择 PCAP 或 PCAPNG。原列表已保留。");return;
   }
  }catch(IOException e){state.setText("读取失败，请检查文件是否完整和可读。");return;}
  if(!all.isEmpty()){
   var a=new Alert(Alert.AlertType.CONFIRMATION,"打开新会话会替换当前列表和标记，请先保存需要的数据。",ButtonType.OK,ButtonType.CANCEL);
   a.setHeaderText("替换当前列表？");a.initOwner(window);if(a.showAndWait().orElse(ButtonType.CANCEL)!=ButtonType.OK)return;
  }
  cancelled=false;live=file==null;paused=false;pause.setText("暂停显示");lock(true);clearRows();table.getSortOrder().clear();
  state.setText(file==null?"正在采集网卡 "+nic+"   ·   本机地址过滤":"正在读取 "+file.getName());
  Thread.ofPlatform().daemon().start(()->{
   String result=file==null?"采集结束":file.getName()+"   ·   已读取";
   try{
    Owners owners=file==null?Owners.open(nic):null;
    try {
    Consumer<Packet> emit=p->{
     if(cancelled)throw new CancellationException();
     if(owners!=null)p.owner=owners.lookup(p);
     try{pending.put(p);}catch(InterruptedException e){throw new CancellationException();}
    };
    if(file==null)capture.read(nic,()->cancelled,emit);
    else try(InputStream in=Files.newInputStream(file.toPath())){Packet.parse(in,emit);}
    } finally {if(owners instanceof UnixOwners unix)unix.close();}
   }catch(Exception | LinkageError e){result="读取中断 "+e;}
   String message=cancelled?"已停止":result;
   Platform.runLater(()->{paused=false;drain();live=false;lock(false);state.setText(message);});
  });
 }
 void saveRaw(){
  if(view.isEmpty())return;
  FileChooser picker=new FileChooser();picker.setInitialFileName("filtered.pcapng");picker.setTitle("保存筛选后的原始字节，含敏感信息");File f=picker.showSaveDialog(window);if(f==null)return;
  var rows=List.copyOf(view);lock(true);stop.setVisible(false);state.setText("正在保存…");
  Thread.startVirtualThread(()->{
   try(var out=new BufferedOutputStream(Files.newOutputStream(f.toPath()))){WriterNG.write(out,rows);Platform.runLater(()->state.setText("已保存 "+rows.size()+" 包  "+f));}
   catch(IOException e){Platform.runLater(()->state.setText(e.toString()));}
   finally{Platform.runLater(()->lock(false));}
  });
 }
 void export(){
  FileChooser picker=new FileChooser();picker.setInitialFileName("NetCat.csv");File f=picker.showSaveDialog(window);if(f==null)return;
  try(var out=Files.newBufferedWriter(f.toPath())){
   out.write("\ufeff序号,Unix毫秒,本机程序,PID,方向,匹配依据,源地址,目的地址,协议,字节,异常,摘要\r\n");
   for(Packet p:table.getItems())out.write(p.id+","+p.ms+","+Insights.csvOwner(p.owner)+","+p.endpoint(true)+","+p.endpoint(false)+","+p.proto+","+p.len+","+p.warn+",\""+p.info.replace("\"","\"\"")+"\"\r\n");
   state.setText("已导出筛选结果，包含程序、地址及 DNS 域名  "+f);
  }catch(IOException e){state.setText(e.toString());}
 }
 public static void main(String[] args){launch(args);}
}
