# Nút "Lưu phụ đề hiện có": lấy đúng các hàm trong AutoSub.java ra chạy với dữ liệu giả.
import re,subprocess,tempfile,os
R=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../../..')
s=open(R+'/app/src/main/java/com/sonhoang/pikpakreader/AutoSub.java',encoding='utf8').read()
def fn(head):
    i=s.index('    '+head); return s[i:s.index('\n    }\n',i)+7]
code=''.join(fn(h) for h in ('private boolean noHole()','private String srtOf(','private String srtName(','private String savedBy()','String saveNow()','private String engineName()','private static String srtTime(','private static String clock(','static String subLabel(','static String langName('))
T='''import java.util.*; import java.nio.charset.StandardCharsets;
class LocalSubs { static final String PART=".dang-do.", SHOWN="Phu de"; static String base(String t){return t;} static boolean inDownload(Object c){return true;} }
public class T {
 static class Line { long start,end; String text,vi; String tr(String l){return vi;} }
 Object ctx; List<Line> lines=new ArrayList<>(); List<long[]> done=new ArrayList<>(); String lang="vi",title="ABC-123",pick="",cacheAsr="",subsTag="",alt=null; boolean para,viet,tinyPick,cues,srtSaved,readerEnded;
 Map<String,String> out=new TreeMap<>(); String writeSrt(String n,byte[] d){out.put(n,new String(d,StandardCharsets.UTF_8));return n;}
 void add(long a,long b,String t,String v){Line l=new Line();l.start=a;l.end=b;l.text=t;l.vi=v;lines.add(l);}
CODE
 static int bad; static void ok(String w,boolean b){ if(!b)bad++; System.out.println((b?"PASS ":"FAIL ")+w); }
 public static void main(String[] z){
  T t=new T(); ok("chưa có câu", t.saveNow().startsWith("Chưa nghe")&&t.out.isEmpty());
  t.tinyPick=true; t.pick="tiny"; t.cacheAsr="tiny"; t.add(1000,2500,"はい","Vâng"); t.add(3000,4000,"ああ",""); t.add(65000,66000,"次",null); t.done.add(new long[]{0,70000});
  String m=t.saveNow(); System.out.println(m); System.out.println(t.out);
  ok("dở: hai file", t.out.keySet().equals(new TreeSet<>(Arrays.asList("ABC-123.dang-do.tinyasr.goc.srt","ABC-123.dang-do.tinyasr.vi.srt"))));
  ok("gốc đủ câu, dịch bỏ câu chưa dịch", t.out.get("ABC-123.dang-do.tinyasr.goc.srt").contains("3\\n00:01:05,000 --> 00:01:06,000\\n次")&&!t.out.get("ABC-123.dang-do.tinyasr.vi.srt").contains("次")&&t.out.get("ABC-123.dang-do.tinyasr.vi.srt").contains("Vâng"));
  t.out.clear(); t.readerEnded=true; t.saveNow(); ok("nghe xong, dịch dở", t.out.containsKey("ABC-123.ai.tinyasr.goc.srt")&&t.out.containsKey("ABC-123.dang-do.tinyasr.vi.srt"));
  t.out.clear(); t.lines.get(2).vi="Tiếp"; m=t.saveNow(); ok("xong hết", t.out.containsKey("ABC-123.ai.tinyasr.vi.srt")&&!m.contains("phút"));
  t.out.clear(); t.done.clear(); t.done.add(new long[]{60000,70000}); t.saveNow(); ok("nghe từ giữa phim là dở", t.out.containsKey("ABC-123.dang-do.tinyasr.goc.srt"));
  t.out.clear(); t.pick="nano"; t.tinyPick=false; t.cacheAsr=""; t.lang=""; t.saveNow(); ok("Cohere, tiếng gốc", t.out.keySet().equals(Collections.singleton("ABC-123.dang-do.coherenano.goc.srt")));
  ok("tên hiện", subLabel("ABC-123.dang-do.tinyasr.goc.srt").equals("Đang dở · TinyASR · tiếng gốc")&&subLabel("a.ai.tinyasr.vi.srt").equals("Phụ đề AI · TinyASR · tiếng Việt")&&subLabel("a.ai.vi.srt").equals("Phụ đề AI · tiếng Việt"));
  ok("bản có số",subLabel("a.ai.tinyasr.vi (2).srt").equals("Phụ đề AI · TinyASR · tiếng Việt (2)")&&subLabel("a (2).srt").equals("a (2).srt"));
  t.out.clear(); t.cues=true; t.lang="vi"; for(Line l:t.lines)l.vi="x"; t.subsTag="tujaabcd"; t.saveNow(); t.subsTag="tuenbcde"; t.saveNow();
  System.out.println(t.out.keySet()+" "+subLabel("ABC-123.dich.tujaabcd.vi.srt"));
  ok("dịch hai phụ đề là hai file", t.out.keySet().equals(new TreeSet<>(Arrays.asList("ABC-123.dich.tujaabcd.vi.srt","ABC-123.dich.tuenbcde.vi.srt"))));
  ok("tên hiện của bản dịch", subLabel("ABC-123.dich.tujaabcd.vi.srt").equals("Dịch từ phụ đề tiếng Nhật · tiếng Việt · bản abcd")&&subLabel("a.dich.sensevoice.vi.srt").equals("Dịch phụ đề có sẵn · tiếng Việt")&&subLabel("a.dang-do.tuxxabcd.en.srt").startsWith("Đang dở · Dịch phụ đề có sẵn"));
  System.out.println("SAI: "+bad); if(bad>0)System.exit(1);
 }}'''.replace('CODE',code)
d=tempfile.mkdtemp(); open(d+'/T.java','w',encoding='utf8').write(T)
subprocess.run(['javac','-nowarn','-encoding','UTF-8','-d',d,d+'/T.java'],check=True); subprocess.run(['java','-Dfile.encoding=UTF-8','-Dstdout.encoding=UTF-8','-cp',d,'T'],check=True)
