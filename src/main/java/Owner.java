record Owner(long pid,String name,String file,String direction,String method) {
 static final Owner OFFLINE=missing("离线文件未提供进程信息");
 static Owner missing(String why){return new Owner(0,"—","","",why);}
 String label(){return pid==0?method:direction+"   "+name+"   ·   PID "+pid+"   ·   "+method;}
 static Owner resolve(long pid,long at,String direction,String method){
  var process=ProcessHandle.of(pid);
  if(process.isEmpty())return missing("进程已退出或无法访问");
  var info=process.get().info();
  if(info.startInstant().isPresent()&&info.startInstant().get().toEpochMilli()>at)return missing("进程在抓包后才启动");
  String path=info.command().orElse("");
  String name=path.isBlank()?"PID "+pid:new java.io.File(path).getName();
  return new Owner(pid,name,path,direction,method);
 }
}
