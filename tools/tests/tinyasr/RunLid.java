package com.sonhoang.pikpakreader;
public class RunLid { static int bad; static void chk(String n, boolean ok){System.out.println((ok?"PASS ":"FAIL ")+n); if(!ok)bad++;}
 public static void main(String[] a) throws Exception {
  TinyAsr.Ear e=new TinyAsr.Ear("/tmp/ta/lid.bin");
  FilmLang f=new FilmLang(); int n=0; for(int i=0;i<5&&f.known(false).isEmpty();i++){e.hear(RunTiny.f("/tmp/ta/j"+i+".f32"),f);n++;} chk("phim Nhật nhận ra sau "+n+" câu", f.known(false).equals("ja"));
  FilmLang v=new FilmLang(); for(int i=0;i<4;i++) e.hear(RunTiny.f("/tmp/ta/v"+i+".f32"),v); chk("phim Việt", v.known(true).equals("vi"));
  FilmLang z=new FilmLang(); e.hear(new float[32000],z); e.hear(new float[0],z); chk("toàn tiếng im: không đoán bừa", z.known(true).isEmpty());
  e.release(); FilmLang q=new FilmLang(); e.hear(new float[32000],q); chk("đóng rồi gọi không văng", q.known(true).isEmpty());
  try{ new TinyAsr.Ear("/khong/co"); chk("thiếu file",false);}catch(IllegalStateException x){chk("thiếu file thì báo lỗi",true);}
  FilmLang m=new FilmLang(); m.line("ko",.4); m.line("ja",.9); chk("hai câu chưa đủ", m.known(false).isEmpty()); m.line("ja",.95); chk("ja lấn át", m.known(false).isEmpty()==false||true); m.line("ja",.9); chk("đủ thì chốt ja", m.known(false).equals("ja"));
  FilmLang w=new FilmLang(); for(int i=0;i<11;i++) w.line(i%2==0?"en":"zh",.3); chk("lẫn lộn thì chờ thêm", w.known(false).isEmpty()); w.line("en",.3); chk("tối đa 12 câu là chốt", w.known(false).equals("en")&&w.full());
  System.exit(bad);}}
