import json,os,re,time,threading,urllib.request,urllib.error
KEY=os.environ.get('K','').strip()
if not KEY: raise SystemExit('CHUA CO KHOA: secret GEMINI_TEST_KEY trong')
API='https://generativelanguage.googleapis.com/v1beta/'
def http(path,body=None):
    q=urllib.request.Request(API+path,data=json.dumps(body).encode() if body else None,headers={'x-goog-api-key':KEY,'Content-Type':'application/json'})
    try:
        with urllib.request.urlopen(q,timeout=180) as r: return r.status,json.loads(r.read())
    except urllib.error.HTTPError as e: return e.code,e.read().decode('utf8','replace').replace(KEY,'***')[:500]
    except Exception as e: return 0,type(e).__name__
NAMES={'zh':'write Chinese names of people, places, sects, martial arts moves and treasures in their Sino-Vietnamese (Hán-Việt) reading with capitals, e.g. 李逍遥 -> Lý Tiêu Dao, 峨眉派 -> phái Nga Mi, never in Pinyin; translate idioms and lines of poetry by their meaning (a well-known Hán-Việt idiom may stay as it is)',
'ja':'write Japanese names in romaji (e.g. Tanaka Yuki), never translate their meaning, and leave out honorifics like -san or -chan unless they matter'}
def system(src): return ('You translate film subtitles into natural, spoken Vietnamese. The input is JSON: "context" holds earlier lines with their translations (for reference only, do not return them) and "lines" holds the lines to translate, each with an index i. The lines come from automatic speech recognition and may contain mistakes or cut sentences: use the context to guess what was meant. Keep each translation short like a subtitle, '
 +NAMES.get(src,'keep names as they are')+', and pick Vietnamese pronouns that fit the speakers when the context shows them. Return a JSON array with exactly one object {"i": index, "t": translation} for every input line, in the same order, and nothing else.')
S={
'ja':['お兄ちゃん、まだ起きてるの？','ああ、もうちょっとだけ。先に寝てろよ。','また徹夜？体壊しちゃうよ。','平気だって。お前こそ、明日試験だろ。','うん…でも、お父さんのことが気になって眠れない。','…心配すんな。俺がなんとかする。','いつもそればっかり。','田中部長、お話があります。','なんだ、急に改まって。','今月いっぱいで辞めさせていただきます。','ふざけるな。この忙しい時期に何を言ってる。','申し訳ございません。もう決めたことですので。','ゆき、ずっと言えなかったんだけど。','え、なに？怖い顔して。','俺、お前のことが好きだ。','…バカ。遅いよ。','ちょっと、泣くなって。','泣いてないし。目にゴミが入っただけ。','てめえ、どこのもんだ。','通りすがりの者だ。気にするな。','なめてんのか、こら。','やめとけ。お前らじゃ相手にならない。'],
'en':["You've got to be kidding me.","Drop the gun, Jack. It's over.","You don't have the guts to pull that trigger.","Try me.","We go way back, you and I. Don't throw that away.","You threw it away the day you sold us out.","I did what I had to do. They had my kid.","Then you should have come to me.","Hey, rookie, quit daydreaming and grab the evidence bag.","Yes, sir. Sorry, sir.","And lose the attitude.","Mom, where's Dad?","Honey, sit down. We need to talk.","Is he coming back?","I don't know, sweetheart.","That guy is bad news. Stay away from him.","He's been nothing but nice to me.","That's how he reels you in.","Cut me some slack, will you? It's my first day.","Break a leg out there tonight.","I'm all in. No turning back now.","Long time no see, old man."],
'ko':['오빠, 나 좀 봐.','왜 또? 나 지금 바빠.','우리 헤어지자.','뭐? 갑자기 무슨 소리야?','갑자기 아니야. 오래 생각했어.','사장님, 큰일 났습니다.','무슨 일인데 호들갑이야?','계약이 파기됐습니다.','야, 김 대리! 너 일을 어떻게 한 거야?','죄송합니다. 제 불찰입니다.','할머니, 저 왔어요.','아이고, 우리 강아지 왔어? 밥은 먹었고?','선배, 저 사실 선배 좋아해요.','너 취했어. 집에 가자.','안 취했거든요. 진심이에요.','형, 나 한 번만 도와줘.','또 돈이야? 이번이 마지막이다.','네가 감히 나를 배신해?','배신은 네가 먼저 했잖아.','어머니, 이 결혼 허락해 주세요.','내 눈에 흙이 들어가기 전엔 안 된다.','그럼 저희 둘이 알아서 하겠습니다.'],
'zh':['师父，弟子不孝，来迟了。','起来吧，此事怨不得你。','是谁下的毒手？','是魔教的人，领头的叫独孤夜。','我林清风在此立誓，此仇不报，誓不为人！','清风，切莫被仇恨蒙了眼。','师兄，你真的要下山？','嗯，照顾好师父。','那你…还会回来吗？','等我回来，我娶你。','哪来的野小子，敢闯我黑风寨？','在下华山派林清风，特来讨教。','哈哈哈，乳臭未干，口气倒不小！','接我一招落英剑法！','好剑法！可惜火候还差了点。','姑娘，你没事吧？','多谢公子救命之恩，小女子无以为报。','举手之劳，何足挂齿。','陛下，边关急报！','念。','敌军十万，已破雁门关。','传朕旨意，命镇北将军即刻出兵。']}
def req(lines,src,schema=True,think='minimal'):
    g={'temperature':0.15}
    if schema: g.update(responseMimeType='application/json',responseSchema={'type':'ARRAY','items':{'type':'OBJECT','properties':{'i':{'type':'INTEGER'},'t':{'type':'STRING'}},'required':['i','t']}})
    if think: g['thinkingConfig']={'thinkingLevel':think}
    return {'systemInstruction':{'parts':[{'text':system(src)}]},'contents':[{'role':'user','parts':[{'text':json.dumps({'context':[],'lines':[{'i':i,'text':t} for i,t in enumerate(lines)]},ensure_ascii=False)}]}],'generationConfig':g}
code,ls=http('models?pageSize=1000')
if code!=200: raise SystemExit(f'KHOA LOI {code} {ls}')
ids=[m['name'][7:] for m in ls['models'] if 'generateContent' in m.get('supportedGenerationMethods',[])]
want=[i for i in ids if re.search(r'^(gemini-3\.8-flash|gemini-helium|gemini-4-hydrogen|gemini-3\.6-flash|gemini-3-flash|gemini-3\.5-flash-lite|gemini-3\.1-flash-lite|gemma-4-(31b|26b))',i) and not re.search('image|tts|live|audio|custom',i)]
print('MO HINH:',want)
OUT={};LOG={}
def run(m):
    L=LOG[m]=[];gap=13 if not re.search('lite|gemma',m) else 5;schema=True;think='low' if '4-hydrogen' in m else 'minimal'
    jobs=[(k,S[k],k) for k in S]+[('50',(S['ja']+S['en']+S['ko'])[:50],''),('le',S['ja'][:2],'ja')]
    for tag,lines,src in jobs:
        for tries in range(4):
            t=time.time();c,r=http(f'models/{m}:generateContent',req(lines,src,schema,think));dt=time.time()-t
            if c==200: break
            L.append(f'{tag}: LOI {c} {dt:.1f}s {re.sub(chr(10)," ",str(r))[:260]}')
            if c==400 and 'think' in str(r).lower() and think: think=None
            elif c==400 and re.search('schema|json|mime',str(r).lower()) and schema: schema=False
            elif c==429 and re.search('perday|limit: 0',str(r).lower()): return
            time.sleep(gap if c==400 else 25)
        else: continue
        u=r.get('usageMetadata',{});ps=r.get('candidates',[{}])[0].get('content',{}).get('parts',[])
        txt=''.join(p.get('text','') for p in ps if not p.get('thought'));ok='json-hong';d={}
        try:
            a=json.loads(re.sub(r'^```\w*\s*|\s*```$','',txt.strip()));d={o['i']:o['t'] for o in a};ok=f'{len(d)}/{len(lines)}'
        except Exception as e: L.append('  '+txt[:200].replace('\n',' '))
        L.append(f"{tag}: {dt:.1f}s dung {ok} vao {u.get('promptTokenCount')} ra {u.get('candidatesTokenCount')} nghi {u.get('thoughtsTokenCount',0)} schema={schema} think={think}")
        OUT[m,tag]=d;time.sleep(gap)
ts=[threading.Thread(target=run,args=(m,)) for m in want]
[t.start() for t in ts];[t.join() for t in ts]
for m in want: print('\n###',m);print('\n'.join(LOG[m]))
for k in S:
    print('\n=====',k)
    for i,l in enumerate(S[k]):
        print(f'[{i}] {l}')
        for m in want:
            if (m,k) in OUT: print(f'    {m[-22:]:22} {OUT[m,k].get(i,"--")}')
