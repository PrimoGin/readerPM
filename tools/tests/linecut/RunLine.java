package com.sonhoang.pikpakreader;
import java.nio.file.*;import java.util.*;
/** Cắt câu: chạy trên câu nghe thật (tệp .srt tuỳ chọn) và âm thanh giả. */
public class RunLine {
  static int bad; static void ok(String w,boolean b){ if(!b)bad++; System.out.println((b?"PASS ":"FAIL ")+w); }
  public static void main(String[] a) throws Exception {
    String[] t={"あれなんか出てますかあれなんかテンションの作品の中で2人でプレイしてます2人とも全部そうです今言ったの。",
      "自分より上しかほとんどいなかった例えばファンの方もそうですね。高校卒業して就職してから20歳とか来てくださった方々とか",
      "分からないって気持ちよくて気持ちよくて苦しいぐらいの方が見たい。そうですね。","30歳になるまでに30歳になります",
      "今天天气非常好我们一起去公园散步然后再去吃饭好不好你觉得怎么样呢朋友们","はい。","。","ああああああああああああああああああああああああああああああああああああ"};
    for(String s:t){ List<String> p=LineCut.split(s,s.length()*250L); System.out.println(p); boolean g=String.join("",p).equals(s);
      for(String x:p) g&=x.length()<=31&&!x.isEmpty()&&(p.size()==1||"。、ィー".indexOf(x.charAt(0))<0); ok("đủ chữ, đúng cỡ",g); }
    ok("nói chậm thì ngắn hơn",LineCut.split(t[3],16000).size()==2);
    ok("プレイ không đứt",LineCut.split(t[0],15000).stream().noneMatch(x->x.endsWith("プ")));
    ok("tiếng Anh như cũ",LineCut.split("Well, I was thinking about it for a while, and then I called him to say that it was over.",0).size()>=2);
    for(String s:new String[]{"Tôi thực sự không biết nữa... anh có thể nói lại cho tôi nghe được không?","Anh ta đã trả cho họ tổng cộng 1,500,000 đồng vào ngày hôm qua rồi","The total price of this one is 3.5 million dollars and that is final","What are you talking about?! I never said \"anything like that.\" Not to her","昨日の売り上げは全部で1,500,000円でしたって言ってましたよ本当に"}){ List<String> p=LineCut.split(s,0); System.out.println(p); boolean g=String.join("",p).replace(" ","").equals(s.replace(" ",""));
      for(String x:p) g&=".,!?".indexOf(x.charAt(0))<0&&!x.matches(".*\\d[.,]")&&!x.isEmpty(); ok("dấu và số không đứt",g); }
    ok("cắt ở dấu",LineCut.split("Tôi thực sự không biết nữa... anh có thể nói lại không anh ơi?",0).get(0).endsWith("nữa..."));
    // 2 s nói, 8 s im, 2 s nói
    float[] x=new float[16000*12]; Random r=new Random(1); for(int i=0;i<x.length;i++){double s=i/16000.0; x[i]=(float)((s<2||s>10?0.2:0.002)*r.nextGaussian());}
    LineCut.Voice v=LineCut.voice(x,0,x.length); long[][] q=LineCut.times(Arrays.asList("あいうえおかきく","けこさしすせそた"),5000,17000,v); System.out.println(Arrays.deepToString(q)+" "+v.ms());
    ok("bỏ khoảng lặng",Math.abs(q[0][1]-7300)<150&&Math.abs(q[1][0]-15000)<150&&q[1][1]==17000);
    ok("im hẳn",LineCut.voice(new float[32000],0,32000)==null&&LineCut.voice(new float[10],0,10)==null);
    for(int n=1;n<9;n++){ List<String> p=new ArrayList<>(); for(int i=0;i<n;i++)p.add("あいうえお"); for(LineCut.Voice z:new LineCut.Voice[]{v,null}){ long[][] m=LineCut.times(p,0,12000,z); boolean g=m[n-1][1]==12000; for(int i=0;i<n;i++) g&=m[i][1]>m[i][0]&&(i==0||m[i][0]>=m[i-1][1]); if(!g)ok("giờ tăng dần "+n+Arrays.deepToString(m),false);} }
    if(a.length>0){ String s=new String(Files.readAllBytes(Paths.get(a[0])),"UTF-8"); StringBuilder run=new StringBuilder(); long st=0,end=-1; int worst=0;
      for(String b:(s.trim()+"\n\n0\n99:00:00,000 --> 99:00:01,000\nx").split("\n\\s*\n")){ String[] l=b.trim().split("\n"); if(l.length<3)continue; String[] c=l[1].split(" --> "); long f=ms(c[0]),e=ms(c[1]);
        if(end>=0&&f!=end){ List<String> p=LineCut.split(run.toString(),end-st); long[][] m=LineCut.times(p,st,end,null); for(int i=0;i<m.length;i++){ worst=(int)Math.max(worst,m[i][1]-m[i][0]); if(p.get(i).length()>30||m[i][1]-m[i][0]>7000||"。、".indexOf(p.get(i).charAt(0))>=0)System.out.println("? "+(m[i][1]-m[i][0])+" "+p.get(i)); } if(run.length()>28)System.out.println(String.join(" / ",p)); run.setLength(0); st=f; }
        if(end<0)st=f; run.append(l[2]); end=e; } System.out.println("dài nhất "+worst+" ms"); }
    System.out.println("SAI: "+bad); if(bad>0)System.exit(1);
  }
  static long ms(String s){ String[] p=s.trim().split("[:,]"); return ((Long.parseLong(p[0])*60+Long.parseLong(p[1]))*60+Long.parseLong(p[2]))*1000+Long.parseLong(p[3]); }
}
