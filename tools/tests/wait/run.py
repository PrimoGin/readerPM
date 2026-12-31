# "Chờ phụ đề" không giữ phim mãi, phần đã nghe lưu đúng chỗ, tín hiệu hết phim không rơi: lấy đúng mã trong AutoSub.java ra chạy.
import os,re,subprocess,tempfile
R=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../../..')
s=open(R+'/app/src/main/java/com/sonhoang/pikpakreader/AutoSub.java',encoding='utf8').read()
def fn(h):
    i=s.index('    '+h); e=s.index('\n',i); return s[i:e+1] if s[i:e].endswith('}') else s[i:s.index('\n    }\n',i)+7]
code=''.join(fn(h) for h in ('private synchronized long readyAhead(','private boolean waitsTr()','private synchronized int readyLines(','private void waitCheck(','private void releaseWait(','private synchronized String[] linesAt(','private synchronized List<Line> at(','private void maybeSrt()','private boolean noHole()'))
i=s.index('                    readerEnded = true;\n                    //'); eos=s[i:s.index('// another reader took over',i)]
i=s.index('                long sure ='); sure=s[i:s.index(';',i)+1]
T='''import java.nio.charset.StandardCharsets; import java.util.*; import java.util.concurrent.*;
class Prefs { static boolean aiWait(Object c){return true;} }
class SubLook { static boolean both(Object c){return true;} }
class WaitCard { WaitCard(Object o){} void hide(){} void show(String a,String b,float p,Runnable r){} }
public class T {
 static class Line { long shownAt=-1; String text=""; long start,end; String tr; String tr(String l){return tr;} Line(long s,long e,String t){start=s;end=e;tr=t;} }
 static class Reader { long durationMs=7200000; } static class U { List<String> notes=new ArrayList<>(); void note(String s){notes.add(s);} boolean held; void hold(boolean b){held=b;} Object overlay(){return null;} }
 static final int TR_STUCK=3; static final long WAIT_FOR_MS=60000;
 Object ctx; U ui=new U(); Reader reader=new Reader(); List<Line> lines=new ArrayList<>(); List<long[]> done=new ArrayList<>(); long[] curRange={0,300000}; String lang="vi",loadError; boolean cues,trOn=true,closed,ahead=true,waitArmed=true,waiting,readerEnded; int trFails; long waitAt,lastCardAt,readyNow,needNow,sureMs; WaitCard card;
 LinkedBlockingQueue<Object> queue=new LinkedBlockingQueue<>(3); static final Object EOS="hết";
CODE
 void end(){ EOSCODE }
 long sure(){ SURECODE return sure; }

 static long clock; static class H { Runnable r; void post(Runnable x){x.run();} void postDelayed(Runnable x,long ms){r=x;} } H main=new H();
 boolean dirty,srtSaved,full; volatile boolean heardAll; int srtFails; long srtNext; List<String> files=new ArrayList<>(); void save(){}
 String srtOf(String l){return "x";} String srtName(String l,boolean p){return "a.srt";} synchronized String writeSrt(String n,byte[] d){ if(full) return null; files.add(n); return n; }
 static String show(T t,long p){ String[] x=t.linesAt(p); return x[0].replace("\\n","|")+(x[1]==null?"":" / "+x[1].replace("\\n","|")); }
 static Line line(long s,long e,String o,String v){ Line l=new Line(s,e,v); l.text=o; return l; }
 static void more() throws Exception {
  T t=new T(); t.cues=true; t.lines.addAll(Arrays.asList(line(0,10000,"sign","biển"),line(2000,4000,"b",null),line(4000,6000,"c","C"),line(5000,7000,"d","D")));
  ok("một câu",show(t,1000).equals("biển / sign")); ok("hai câu cùng lúc",show(t,3000).equals("biển|b / sign|b")); ok("nối đuôi thì không chớp",show(t,3900).equals("biển|C / sign|c"));
  ok("ba câu",show(t,5500).equals("biển|C|D / sign|c|d")); ok("câu sau hết, câu dài còn",show(t,8500).equals("biển / sign")); ok("hết",show(t,11000).isEmpty());
  t.cues=false; ok("phim nghe: một câu một lúc",show(t,3000).equals("b"));
  t=new T(); t.lines.add(line(0,900,"a","A")); t.done.add(new long[]{0,9000}); t.curRange=null; t.readerEnded=true; t.maybeSrt(); ok("đọc xong mà chưa nghe hết: chưa lưu",t.files.isEmpty());
  t.heardAll=true; t.full=true; t.maybeSrt(); t.maybeSrt(); ok("máy đầy: báo một lần, chưa coi là đã lưu",!t.srtSaved&&t.ui.notes.size()==1&&t.srtFails==1);
  clock+=31000; t.main.r.run(); Thread.sleep(200); ok("thử lại sau 31 giây, không báo thêm",t.srtFails==2&&t.ui.notes.size()==1);
  t.full=false; clock+=31000; t.main.r.run(); Thread.sleep(200); t.maybeSrt(); ok("có chỗ thì lưu, một lần",t.srtSaved&&t.files.size()==1&&t.ui.notes.size()==2);
 }
 static int bad; static void ok(String w,boolean b){ if(!b)bad++; System.out.println((b?"PASS ":"FAIL ")+w); }
 static T t(){ T t=new T(); for(int i=1;i<60;i++) t.lines.add(new Line(i*4000,i*4000+3000,null)); t.waitCheck(0); return t; }
 public static void main(String[] z) throws Exception {
  T t=t(); ok("đang dịch: chờ",t.ui.held); t.waitCheck(0); ok("vẫn chờ",t.ui.held); for(Line l:t.lines)l.tr="x"; t.waitCheck(0); ok("dịch xong: phát",!t.ui.held);
  t=t(); t.trOn=false; t.waitCheck(0); ok("hết lượt dịch: phát",!t.ui.held);
  t=t(); t.trFails=3; t.waitCheck(0); ok("dịch hỏng 3 lần liền: phát",!t.ui.held);
  t=new T(); t.curRange=null; t.waitCheck(0); boolean h=t.ui.held; t.loadError="x"; t.waitCheck(0); ok("mô hình nghe không mở được: phát",h&&!t.ui.held);
  t=new T(); t.trOn=false; t.curRange=new long[]{0,20000}; t.waitCheck(0); ok("không dịch mà mới nghe 20 giây: vẫn chờ nghe",t.ui.held);
  t=new T(); t.sureMs=280000; ok("câu đang nói dở để lần sau nghe lại",t.sure()==280000); t.sureMs=400000; ok("không quá chỗ đã nghe",t.sure()==300000);
  T q=new T(); for(int i=0;i<3;i++)q.queue.add(i); Thread a=new Thread(q::end); a.start(); Thread.sleep(700); ok("hàng chờ đầy: còn đợi",a.isAlive()); q.queue.take(); a.join(1000); List<Object> l=new ArrayList<>(q.queue); ok("có chỗ là báo hết phim",!a.isAlive()&&l.get(2)==EOS);
  T c=new T(); for(int i=0;i<3;i++)c.queue.add(i); a=new Thread(c::end); a.start(); a.interrupt(); a.join(1000); ok("đổi bộ đọc thì thôi",!a.isAlive()&&!c.queue.contains(EOS));
  more();
  System.out.println("SAI: "+bad); if(bad>0)System.exit(1);
 }}'''.replace('EOSCODE',eos+'\n').replace('SURECODE',sure).replace('CODE',code).replace('android.view.ViewGroup','Object').replace('android.os.SystemClock.elapsedRealtime()','clock').replace('android.os.SystemClock.uptimeMillis()','System.currentTimeMillis()')
d=tempfile.mkdtemp(); open(d+'/T.java','w',encoding='utf8').write(T)
subprocess.run(['javac','-nowarn','-encoding','UTF-8','-d',d,d+'/T.java'],check=True); subprocess.run(['java','-Dfile.encoding=UTF-8','-Dstdout.encoding=UTF-8','-cp',d,'T'],check=True)
