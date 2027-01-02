# "Tạo phụ đề cả phim" và "Dịch bằng…": nghe đủ các đoạn rồi mới lưu, tên file, .srt, nhật ký không lộ link và tên phim.
# Lấy đúng mã trong AutoSub, SubTranslate, PlayLog ra chạy: python3 tools/tests/wholesub/run.py
import os,re,subprocess,tempfile
R=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../../..')+'/app/src/main/java/com/sonhoang/pikpakreader/'
def src(f): return open(R+f+'.java',encoding='utf8').read()
def fn(f,h):
    s=src(f); i=s.index('    '+h); e=s.index('\n',i); return s[i:e+1] if s[i:e].endswith('}') else s[i:s.index('\n    }\n',i)+7]
code=''.join(fn('AutoSub',h) for h in ('private void wholeEnd()','private synchronized long firstHole(','private boolean noHole()'))
code+=''.join(fn('SubTranslate',h) for h in ('static String base(','static String nameFor(','static String srt(','private static String time('))
code+=''.join(fn('PlayLog',h) for h in ('static String clean(','static String why('))
T='''import java.util.*; import java.io.File;
public class T {
 static class SubFile { static class Cue { long start,end; Cue(long s,long e){start=s;end=e;} } }
 static class AudioAhead { long durationMs=600000; }
 static final int WORKING=0,SAVED=1,SILENT=2,HOLES=3,NOT_WRITTEN=4;
 boolean closed,ahead=true,readerEnded=true,heardAll,full; int over; long lastHole=-1; AudioAhead reader=new AudioAhead(); File savedFile;
 List<Object> lines=new ArrayList<>(Arrays.asList("x")); List<long[]> done=new ArrayList<>(); List<String> did=new ArrayList<>();
 void startReader(long ms){did.add("đọc "+ms);} void save(){did.add("giữ");}
 void maybeSrt(){did.add("lưu"); if(!full)savedFile=new File("a");} String saveNow(){did.add("lưu dở"); if(!full)savedFile=new File("a"); return "";}
CODE
 static int bad; static void ok(String w,boolean b){ if(!b)bad++; System.out.println((b?"PASS ":"FAIL ")+w); }
 public static void main(String[] z){
  T t=new T(); t.done.add(new long[]{0,599000}); t.wholeEnd(); ok("nghe hết thì lưu",t.over==SAVED&&t.did.equals(Arrays.asList("lưu")));
  t=new T(); t.done.add(new long[]{300000,600000}); t.wholeEnd(); ok("thiếu đầu phim: nghe bù, chưa lưu",t.over==WORKING&&t.did.equals(Arrays.asList("đọc 0")));
  t.done.add(0,new long[]{0,300000}); t.wholeEnd(); ok("bù xong mới lưu",t.over==SAVED);
  t=new T(); t.done.add(new long[]{0,100000}); t.done.add(new long[]{200000,600000}); t.wholeEnd(); t.wholeEnd(); ok("đoạn không đọc được: thử một lần, rồi lưu dở",t.over==HOLES&&t.did.equals(Arrays.asList("đọc 100000","lưu dở")));
  t=new T(); t.done.add(new long[]{0,600000}); t.lines.clear(); t.wholeEnd(); ok("không có lời nói",t.over==SILENT&&!t.did.contains("lưu"));
  t=new T(); t.done.add(new long[]{0,600000}); t.full=true; t.wholeEnd(); ok("máy đầy",t.over==NOT_WRITTEN);
  t=new T(); t.closed=true; t.wholeEnd(); ok("đã dừng thì thôi",t.over==WORKING&&t.did.isEmpty());
  ok("tên bản dịch",nameFor("Phim A.ai.sensevoice.goc.srt","tujaabcd").equals("Phim A.dich.tujaabcd.vi.srt")&&nameFor("Phim A.dang-do.haasja.goc.srt","tujaabcd").equals("Phim A.dich.tujaabcd.vi.srt"));
  ok("tên có số",nameFor("Phim A.ai.parakeet.goc (2).srt","tuenabcd").equals("Phim A (2).dich.tuenabcd.vi.srt"));
  ok("phụ đề tải về",nameFor("ABC-123 · SubtitleCat 9 · English.srt","tuenabcd").equals("ABC-123 · SubtitleCat 9 · English.dich.tuenabcd.vi.srt")&&nameFor("Movie.2019.en.ass","tuenabcd").equals("Movie.2019.en.dich.tuenabcd.vi.srt"));
  ok("srt",srt(Arrays.asList(new SubFile.Cue(1000,2500),new SubFile.Cue(3000,4000),new SubFile.Cue(3661001,3662000)),new String[]{"Chào","","Tạm biệt"})
    .equals("1\\n00:00:01,000 --> 00:00:02,500\\nChào\\n\\n2\\n01:01:01,001 --> 01:01:02,000\\nTạm biệt\\n\\n"));
  Exception e=new RuntimeException("Source error",new java.io.FileNotFoundException("/storage/emulated/0/Download/Phim Bí Mật.mp4: open failed: ENOENT"));
  String w=why(e)+why(new Exception("Response code: 403 https://dl.mypikpak.com/x?token=abc&n=Phim"))+why(new java.net.UnknownHostException("Unable to resolve host \\"dl.mypikpak.com\\": No address"))+why(new Exception("content://media/external/5 failed"));
  System.out.println(w); ok("nhật ký không có link, tên phim",!w.contains("Phim")&&!w.contains("pikpak")&&!w.contains("token")&&!w.contains("media/")&&w.contains("403")&&w.contains("FileNotFoundException"));
  System.out.println("SAI: "+bad); if(bad>0)System.exit(1);
 }}'''.replace('CODE',code)
d=tempfile.mkdtemp(); open(d+'/T.java','w',encoding='utf8').write(T)
subprocess.run(['javac','-nowarn','-encoding','UTF-8','-d',d,d+'/T.java'],check=True); subprocess.run(['java','-Dfile.encoding=UTF-8','-Dstdout.encoding=UTF-8','-cp',d,'T'],check=True)
