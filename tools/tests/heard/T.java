package com.sonhoang.pikpakreader;
public class T { static int bad;
 static void t(String a,String w){String g=HeardText.tidy(a); if(!g.equals(w))bad++; System.out.println((g.equals(w)?"PASS ":"FAIL ")+a+" -> "+g);}
 static void s(boolean w,String... x){for(String a:x){boolean g=HeardText.sounds(a); if(g!=w){bad++;System.out.println("FAIL sounds "+a+"="+g);}}}
 public static void main(String[] z){
  t("ああああああ","ああ");t("気持ちいいいいい","気持ちいい");t("ダメダメダメダメダメ","ダメダメ");t("すごいーーー","すごいー");
  t("あっ、あっ、あっ、あっ、","あっ、あっ、");t("ありがとうございます、ありがとうございます、ありがとうございます、ありがとうございます、","ありがとうございます、ありがとうございます、");
  t("いいえ、違います。","いいえ、違います。");t("おおおかさん","おおかさん");t("そうそう、そうだよ","そうそう、そうだよ");t("はいはいはい","はいはいはい");
  t("No no no no no","No no no no no");t("100000000円です","100000000円です");t("ドキドキする","ドキドキする");t("待って待って、早く","待って待って、早く");t("東京都京都市","東京都京都市");
  s(true,"ああ","あっ","んっ、んっ","はぁ、はぁ…","アァーッ","ああん","ふぅ","ううっ","ん","あああ、ああっ","啊啊啊","はあ。");
  s(false,"はい","いい","うん","ううん","ええ","いえ","いいえ","おい","へえ","え？","ん？","あ、はい","あの","いや","ああ、そう","うえ","あい","家","母","Yes","嗯，好","うわあ","えっ","おお","イク","いく","はは","ああ、いい");
  System.out.println("SAI: "+bad);}}
