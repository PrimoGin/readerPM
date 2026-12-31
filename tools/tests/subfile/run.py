# Đọc file phụ đề: bảng mã, hình vẽ trong .ass, tên nguồn dịch. Lấy đúng mã trong SubFile.java ra chạy.
import os,re,subprocess,tempfile
R=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../../..')
P=R+'/app/src/main/java/com/sonhoang/pikpakreader/'
s=open(P+'SubFile.java',encoding='utf8').read()
code=s[s.index('    /**\n     * The words of a subtitle file in whatever writing'):s.rindex('}')]
def fn(h):
    i=s.index('    '+h); return s[i:s.index('\n    }\n',i)+7]
code+=''.join(fn(h) for h in ('static boolean beside(','private static boolean named(','private static String stripExt('))
T='''import java.nio.charset.*; import java.util.*; import java.util.regex.*; import com.sonhoang.pikpakreader.*;
public class T { static final class Cue { final long start,end; final String text; Cue(long s,long e,String t){start=s;end=e;text=t;} }
CODE
 static int bad; static void ok(String w,boolean b){ if(!b)bad++; System.out.println((b?"PASS ":"FAIL ")+w); }
 static String srt(String... l){ StringBuilder b=new StringBuilder(); int n=0; for(String x:l) b.append(++n).append("\\n00:00:0"+n+",000 --> 00:00:0"+n+",900\\n").append(x).append("\\n\\n"); return b.toString(); }
 static void same(String w,String t,String cs){ String g=decode(t.getBytes(Charset.forName(cs))); ok(w,g.equals(t)); if(!g.equals(t)) System.out.println(g); }
 static List<Cue> c(String... x){ return parse(srt(x)); }
 public static void main(String[] z) throws Exception {
  String ja=srt("それは本当ですか？","はい、昨日学校へ行きました。","カメラを持ってきて"), zh=srt("你在说什么？","我们一起去公园散步吧","好的，没问题。"),
   mix=srt("你在说什么？\\nWhat are you talking about?","好的，没问题。\\nOkay, no problem, I will be there."), vi=srt("Đây là một câu tiếng Việt","Anh thực sự không biết nữa","Được rồi, đi thôi nào"), fr=srt("Où êtes-vous allé hier ?","C'est déjà terminé, mon garçon.");
  for(String cs:new String[]{"UTF-8","UTF-16LE","UTF-16BE","Shift_JIS","EUC-JP","GB18030"}) same("Nhật "+cs,ja,cs);
  for(String cs:new String[]{"UTF-8","GB18030","UTF-16LE"}) { same("Trung "+cs,zh,cs); same("Trung kèm Anh "+cs,mix,cs); }
  same("Pháp 1252",fr,"windows-1252"); same("Việt UTF-8",vi,"UTF-8"); same("Anh",srt("Hello there"),"US-ASCII");
  // Windows-1258 viết dấu thanh thành ký tự riêng sau chữ
  String nfd=java.text.Normalizer.normalize(vi,java.text.Normalizer.Form.NFD); StringBuilder b=new StringBuilder();
  for(String[] p:new String[][]{{"a\\u0302","â"},{"e\\u0302","ê"},{"o\\u0302","ô"},{"a\\u0306","ă"},{"o\\u031B","ơ"},{"u\\u031B","ư"},{"a\\u0323\\u0302","â\\u0323"},{"e\\u0323\\u0302","ê\\u0323"},{"o\\u0323\\u0302","ô\\u0323"}}) nfd=nfd.replace(p[0],p[1]);
  byte[] w=nfd.getBytes(Charset.forName("windows-1258")); ok("mẫu 1258 đủ chữ",new String(w,Charset.forName("windows-1258")).equals(nfd)); ok("Việt 1258",decode(w).equals(vi)); if(!decode(w).equals(vi)) System.out.println(decode(w));
  byte[] u=vi.getBytes(StandardCharsets.UTF_8); byte[] cut=Arrays.copyOf(srt(vi.replace("\\n"," "),vi,vi,vi).getBytes(StandardCharsets.UTF_8),900); int k=cut.length; while((cut[k-1]&0xC0)!=0x80)k--; String half=decode(Arrays.copyOf(cut,k-1)); ok("UTF-8 đứt một chữ vẫn là UTF-8",half.contains("Đây là một câu"));
  String ass="[Events]\\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\\n";
  String d="Dialogue: 0,0:00:01.00,0:00:02.00,D,,0,0,0,,";
  ok("hình vẽ bỏ hẳn",parse(ass+d+"{\\\\an7\\\\p1}m 0 0 l 100 0 100 100{\\\\p0}\\n").isEmpty());
  ok("chữ sau hình vẽ còn",parse(ass+d+"{\\\\p1}m 0 0{\\\\p0}Xin {\\\\i1}chào{\\\\i0}, em\\\\Nnhé\\n").get(0).text.equals("Xin chào, em nhé"));
  ok("\\\\pos, \\\\pbo không phải hình vẽ",parse(ass+d+"{\\\\pos(10,20)\\\\pbo5}Xin chào\\n").get(0).text.equals("Xin chào"));
  String a=tag(c("それは本当ですか？","はい")), e=tag(c("What is it?","I told you the truth")), a2=tag(c("それは本当ですか？","うん"));
  System.out.println(a+" "+e+" "+a2+" "+tag(c("你在说什么？"))+" "+tag(c("Được rồi, đi thôi"))+" "+tag(c("Hola amigo")));
  ok("tên nguồn theo tiếng",a.startsWith("tuja")&&e.startsWith("tuen")&&tag(c("你在说什么？")).startsWith("tuzh")&&tag(c("Được rồi, đi thôi")).startsWith("tuvi")&&tag(c("Hola amigo")).startsWith("tuxx"));
  ok("hai nguồn hai tên, cùng nguồn cùng tên",!a.equals(a2)&&a.equals(tag(c("それは本当ですか？","はい"))));
  ok("đúng khuôn, không thành mã phim",a.matches("tu(ja|ko|zh|vi|en|xx)[a-p]{4}")&&JavCode.find("Phim hay.dich."+a+".vi.srt")==null&&"ABC-123".equals(JavCode.find("ABC-123.dich."+a+".vi.srt")));
  List<Cue> q=parse("1\\n00:00:01,000 --> 00:00:02,000\\nmột\\n2\\n00:00:03,000 --> 00:00:04,000\\nhai\\nba\\n3\\n00:00:05,000 --> 00:00:06,000\\n1945\\n\\n4\\n00:00:07,000 --> 00:00:08,000\\nhết");
  ok("thiếu dòng trống: số thứ tự không dính vào lời",q.size()==4&&q.get(0).text.equals("một")&&q.get(1).text.equals("hai ba")&&q.get(2).text.equals("1945"));
  ok("ký hiệu trang web",c("&quot;Đi&quot; &amp; v&#7873; &#x27;nhà&#39;&nbsp;nhé&hellip; <i>R&D</i> &lt;3 &abc; &#0; &amp;lt;").get(0).text.equals("\\"Đi\\" & về 'nhà' nhé… R&D <3 &abc; &#0; &lt;"));
  List<String> v=Arrays.asList("Phim 1.mkv","Phim 10.mkv","Phim.mkv");
  ok("Phim 1 không nhận Phim 10",beside("Phim 1.srt","Phim 1.mkv",v)&&beside("Phim 1.vi.srt","Phim 1.mkv",v)&&!beside("Phim 10.srt","Phim 1.mkv",v)&&beside("phim 10 [vi].srt","Phim 10.mkv",v));
  ok("Phim không nhận Phim 1",beside("Phim.en.srt","Phim.mkv",v)&&!beside("Phim 1.srt","Phim.mkv",v)&&beside("Phim 1.srt","Phim.mkv",Arrays.asList("Phim.mkv")));
  System.out.println("SAI: "+bad); if(bad>0)System.exit(1);
 }}'''.replace('CODE',code)
d=tempfile.mkdtemp(); open(d+'/T.java','w',encoding='utf8').write(T)
subprocess.run(['javac','-nowarn','-encoding','UTF-8','-d',d,d+'/T.java',P+'JavCode.java'],check=True); subprocess.run(['java','-Dfile.encoding=UTF-8','-Dstdout.encoding=UTF-8','-cp',d,'T'],check=True)
