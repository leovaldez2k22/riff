package com.musicglass.personal.watch

/**
 * The pictures of [Premiere], word for word those of the approved mockup (artifacts/prototypes/intro/v5-premiere.html): each is one triangle
 * over the screen, and all of it is worked out anew for every dot. They speak of linear light, kept as sqrt(c / 6) in what they draw into.
 */
internal object PremiereShaders {
    /** What all of them share: noise, the play sign, the studio everything shines in, and belts of pictures. */
    const val SPACE = """precision highp float;uniform vec2 R;uniform float s,T;uniform vec3 E;uniform mat3 M;uniform float F;
float h1(float n){return fract(sin(n*127.1)*43758.5453);}
float h2(vec2 p){return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453);}
float ns(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h2(i),h2(i+vec2(1,0)),f.x),mix(h2(i+vec2(0,1)),h2(i+vec2(1,1)),f.x),f.y);}
float fb(vec2 p){return .5*ns(p)+.28*ns(p*2.03+7.1)+.15*ns(p*4.1+3.3)+.07*ns(p*8.3+1.7);}
mat2 rot(float a){float c=cos(a),q=sin(a);return mat2(c,-q,q,c);}
vec3 hue(float h){return .55+.45*cos(6.2832*(h+vec3(0.,.33,.67)));}
float play(vec2 p,float z,float r){const float k=1.7320508;p=vec2(p.y,p.x);float q=z-r*1.7320508;p.x=abs(p.x)-q;p.y+=q/k;if(p.x+k*p.y>0.)p=vec2(p.x-k*p.y,-k*p.x-p.y)/2.;p.x-=clamp(p.x,-2.*q,0.);return -length(p)*sign(p.y)-r;}
float box(vec2 p,vec2 b,float r){vec2 q=abs(p)-b+r;return length(max(q,0.))+min(max(q.x,q.y),0.)-r;}
vec3 env(vec3 d){
 vec3 c=mix(vec3(.004,.010,.06),vec3(.015,.10,.62),smoothstep(-.7,1.,d.y));
 float a=d.x+.22*d.y;
 c+=vec3(.16,.55,1.)*1.9*smoothstep(.20,.02,abs(a+.52))*smoothstep(-.9,.2,d.y);
 c+=vec3(.75,.93,1.)*3.6*smoothstep(.055,.0,abs(a+.50));
 c+=vec3(1.,.50,.13)*2.3*smoothstep(.34,.04,abs(a-.50))*smoothstep(-1.,.1,d.y);
 c+=vec3(1.,.86,.62)*4.2*smoothstep(.13,.0,abs(a-.55))*smoothstep(-.6,.3,d.y);
 c+=vec3(1.,.95,.88)*3.*smoothstep(.10,.0,abs(d.y-.80))*smoothstep(.5,.1,abs(d.x));
 return c;}
uniform sampler2D Q;vec3 pic(vec2 id,vec2 u){vec3 c=texture2D(Q,(mod(id,4.)+clamp(u/vec2(1.,.58)+.5,.012,.988))*.25).rgb;return c*c*6.;}
vec4 belt(vec3 o,vec3 d,float r,float h,float n,vec2 lean,float run,float side,float film,out float t){
 o.yz*=rot(lean.x);d.yz*=rot(lean.x);o.xy*=rot(lean.y);d.xy*=rot(lean.y);t=1e3;
 float a=dot(d.xz,d.xz),b=dot(o.xz,d.xz),c=dot(o.xz,o.xz)-r*r,q=b*b-a*c;if(q<0.)return vec4(0.);float k=(-b+side*sqrt(q))/a;vec3 P=o+d*k;if(k<.05||abs(P.y)>h)return vec4(0.);t=k;
 float x=atan(P.x,P.z)/6.28318*n+run,id=floor(x+.5),w=6.28318*r/n,px=.003+k*.0016;vec2 u=vec2((x-id)*w,P.y);id=mod(id,n);vec2 hf=film>.5?vec2(w*.455,h*.66):vec2(w*.43,h*.94);
 float D=box(u,hf,film>.5?.05:.10);vec3 im=pic(vec2(id,floor(r*3.)),u/hf*vec2(.5,.29))*2.0*(1.-.5*dot(u/hf,u/hf)*.5);
 if(film<.5){vec3 e=vec3(.25,.75,2.4)*smoothstep(.030+px,.0,abs(D));return vec4(im*smoothstep(px,-px,D)+e,smoothstep(.02+px,-px,D));}
 float y=abs(u.y)/h,holes=box(vec2((fract(x*6.)-.5)*w/6.,(y-.85)*h),vec2(w*.045,h*.075),.012);
 vec3 c0=vec3(.030,.012,.006)+env(reflect(d,normalize(vec3(P.x,0.,P.z))*side))*vec3(.40,.22,.09);c0+=vec3(2.2,1.05,.28)*smoothstep(.030,.0,abs(y-.985))+vec3(1.4,.62,.15)*smoothstep(.012+px,.0,abs(D));c0=mix(c0,im,smoothstep(px,-px,D));
 return vec4(c0,.96*smoothstep(-px,px,holes));}
vec3 ray(vec2 f){vec2 p=(f-.5*R)/R.y*2.;return M*normalize(vec3(p,F));}
vec4 pack(vec3 c){return vec4(sqrt(clamp(c,0.,6.)/6.),1.);}"""
    /** The sixteen little pictures on one sheet, which the others look at. */
    const val SHEET = """precision highp float;uniform vec2 R;uniform float s,T;uniform vec3 E;uniform mat3 M;uniform float F;
float h1(float n){return fract(sin(n*127.1)*43758.5453);}
float h2(vec2 p){return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453);}
float ns(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h2(i),h2(i+vec2(1,0)),f.x),mix(h2(i+vec2(0,1)),h2(i+vec2(1,1)),f.x),f.y);}
float fb(vec2 p){return .5*ns(p)+.28*ns(p*2.03+7.1)+.15*ns(p*4.1+3.3)+.07*ns(p*8.3+1.7);}
mat2 rot(float a){float c=cos(a),q=sin(a);return mat2(c,-q,q,c);}
vec3 hue(float h){return .55+.45*cos(6.2832*(h+vec3(0.,.33,.67)));}
float play(vec2 p,float z,float r){const float k=1.7320508;p=vec2(p.y,p.x);float q=z-r*1.7320508;p.x=abs(p.x)-q;p.y+=q/k;if(p.x+k*p.y>0.)p=vec2(p.x-k*p.y,-k*p.x-p.y)/2.;p.x-=clamp(p.x,-2.*q,0.);return -length(p)*sign(p.y)-r;}
float box(vec2 p,vec2 b,float r){vec2 q=abs(p)-b+r;return length(max(q,0.))+min(max(q.x,q.y),0.)-r;}
vec3 env(vec3 d){
 vec3 c=mix(vec3(.004,.010,.06),vec3(.015,.10,.62),smoothstep(-.7,1.,d.y));
 float a=d.x+.22*d.y;
 c+=vec3(.16,.55,1.)*1.9*smoothstep(.20,.02,abs(a+.52))*smoothstep(-.9,.2,d.y);
 c+=vec3(.75,.93,1.)*3.6*smoothstep(.055,.0,abs(a+.50));
 c+=vec3(1.,.50,.13)*2.3*smoothstep(.34,.04,abs(a-.50))*smoothstep(-1.,.1,d.y);
 c+=vec3(1.,.86,.62)*4.2*smoothstep(.13,.0,abs(a-.55))*smoothstep(-.6,.3,d.y);
 c+=vec3(1.,.95,.88)*3.*smoothstep(.10,.0,abs(d.y-.80))*smoothstep(.5,.1,abs(d.x));
 return c;}
vec3 ray(vec2 f){vec2 p=(f-.5*R)/R.y*2.;return M*normalize(vec3(p,F));}
vec4 pack(vec3 c){return vec4(sqrt(clamp(c,0.,6.)/6.),1.);}
vec3 pic(vec2 id,vec2 u){float a=h2(id+3.7),b=h2(id+9.1);vec3 A=hue(a*.62+.42),B=hue(a*.62+.62+.15*b);float k=mod(id.x+2.*id.y+16.,4.);vec3 c;
 if(k<1.){float y=u.y+.03,sx=.22*sin(a*20.);c=mix(A,B*.35,smoothstep(-.02,.42,y));float l=length(vec2(u.x-sx,y-.05));c+=vec3(1.9,1.05,.5)*(exp(-l*6.)+smoothstep(.085,.075,l));if(y<0.){c=mix(B*.10,A*.5,exp(y*7.));c+=vec3(1.6,.8,.35)*exp(-abs(u.x-sx)*(9.+y*8.))*(.35+.65*ns(vec2(u.x*4.,y*60.+T*2.)));}c*=1.-.85*smoothstep(.012,-.012,y-.07*fb(vec2(u.x*5.+a*30.,1.)))*step(0.,y);}
 else if(k<2.){float x=u.x*3.+a*20.,w=fb(vec2(x+.4*sin(T*.5),T*.12)),y=u.y+.22-w*.35;c=B*.07;c+=mix(A,B,clamp(u.y*2.+.5,0.,1.))*smoothstep(0.,.05,y)*exp(-max(y,0.)*4.2)*(.35+1.3*ns(vec2(x*6.,T*.6)))*1.7;c+=step(.985,h2(floor(u*60.)))*.7;}
 else if(k<3.){c=mix(A*.10,B*.30,u.y+.5);for(int i=0;i<7;i++){float f=float(i);vec2 o=vec2(h1(f+a*50.)-.5,h1(f+b*70.)-.5)*vec2(1.25,.75);o+=.03*vec2(sin(T*.9+f),cos(T+f*2.));float l=length(u-o),q=.07+.07*h1(f+3.);c+=mix(hue(a+f*.07),vec3(1.5,.8,.35),step(.6,h1(f+a)))*(smoothstep(q,q*.8,l)*.45+smoothstep(q*.82,q,l)*smoothstep(q*1.08,q,l)*.5);}}
 else{c=B*.06;vec2 v=u-vec2(.05,.10);float an=atan(v.y,v.x),l=length(v);c+=mix(A,B,ns(vec2(an*2.,1.)))*pow(ns(vec2(an*13.,3.-T*.4)),4.)*smoothstep(.02,.5,l)*4.5;c+=vec3(1.1,1.,1.4)*exp(-l*11.);}
 return c*c*1.1+c*.35;}
void main(){vec2 g=gl_FragCoord.xy/R*4.;gl_FragColor=pack(pic(floor(g),(fract(g)-.5)*vec2(1.,.58)));}"""
    /** The wall of screens. on: seconds since the first one woke; hot: how far the middle one burns. */
    const val WALL = """uniform float on,hot,rim;
vec3 wall(vec3 o,vec3 d,float soft){
 float a=dot(d.xz,d.xz),b=dot(o.xz,d.xz),c=dot(o.xz,o.xz)-49.,t=(-b+sqrt(max(0.,b*b-a*c)))/a;vec3 P=o+d*t;
 vec2 g=vec2(atan(P.x,P.z)*7./1.18,P.y/.74),id=floor(g+.5),u=(g-id)*vec2(1.18,.74);
 vec3 bg=vec3(.004,.010,.038)*(1.+.5*ns(g*.7));if(abs(id.y)>3.5){float far=abs(P.y)-2.6;return bg+vec3(.02,.12,.55)*exp(-max(0.,far)*1.1)*exp(-abs(P.x)*.30)*min(1.,on)*.7;}
 float D=box(u,vec2(.535,.312),.075),px=.004+soft;
 float ring=length(id*vec2(1.,1.18)),w=clamp((on-ring*.155)*7.,0.,1.);w*=1.-.55*step(.0,on-ring*.155)*step(on-ring*.155,.11)*step(.05,on-ring*.155);w*=step(.0001,on);
 vec3 f=bg*1.6;
 vec3 scr=pic(id,u/vec2(1.07,.62)*vec2(1.,.58));scr=scr*1.5+vec3(.015,.11,.62)*(.55+.45*smoothstep(-.3,.3,u.y));scr*=1.-.55*dot(u,u)*2.;
 float mid=step(ring,.1);
 vec3 off=vec3(.006,.012,.04)+vec3(.02,.05,.14)*smoothstep(.3,-.3,u.y-u.x*.4)*.6;
 vec3 lit=mix(off,scr,w);lit=mix(lit,vec3(1.6,2.4,4.6)*(1.+hot),mid*hot);
 f=mix(f,lit,smoothstep(px,-px,D));
 f+=(vec3(.05,.10,.26)*(1.-w)*.5+vec3(.10,.46,1.6)*w)*smoothstep(.022+px,.0,abs(D-.012));
 f+=vec3(.03,.22,1.)*w*exp(-max(D,0.)*17.)*.75*step(0.,D);
 f+=mid*hot*(vec3(.5,.8,1.6)*exp(-max(D,0.)*3.5)*1.8);
 return f;}
void main(){vec3 d=ray(gl_FragCoord.xy),o=E;vec3 c;
 float fl=-3.05;
 if(d.y<0.&&(fl-o.y)/d.y<9.5&&length((o+d*(fl-o.y)/d.y).xz)<7.){float t=(fl-o.y)/d.y;vec3 P=o+d*t;float m=ns(P.xz*1.4),j=h2(gl_FragCoord.xy);c=vec3(0.);
  for(int i=0;i<6;i++){float q=(float(i)+j)/6.-.5;c+=wall(P,normalize(vec3(d.x+q*.012,-d.y*(1.+q*.42),d.z)),.05);}c=c/6.*(.36+.40*m)*vec3(.6,.78,1.2)+vec3(.003,.006,.03);
  c+=vec3(.02,.06,.24)*smoothstep(.03,.0,abs(fract(length(P.xz)*.9)-.5)*.5)*min(1.,on)*.35;}
 else c=wall(o,d,0.);
 vec3 N=normalize(vec3(0.,-.60,-.80)),U=normalize(vec3(0.,.80,-.60)),O=vec3(0.,4.15,5.1);vec3 g=vec3(0.);float cover=0.;
 for(int i=0;i<9;i++){float f=float(i)/8.;vec3 q=O-N*(1.-f)*.42;float t=dot(q-o,N)/dot(d,N);if(t<0.)continue;vec3 P=o+d*t-q;vec2 u=vec2(P.x,dot(P,U));float D=play(u,1.42,.34),H=play(u-vec2(-.0,0.),.80,.20);float ringy=max(D,-H);
  float a=smoothstep(.012,-.012,ringy);vec3 body=vec3(.006,.016,.075)*(1.+f)+vec3(.01,.05,.25)*rim*f;
  if(i==8){body+=env(reflect(d,vec3(N.x+.12*sin(u.x*3.),N.yz)))*.05*(.2+rim);}
  c=mix(c,body,a);if(i==8||i==0){float e=min(abs(D),abs(H));c+=vec3(.20,.62,2.2)*rim*(smoothstep(.034,.0,e)*(i==8?2.4:.35)+(i==8?.24:.05)*exp(-e*6.5));}}
 vec2 p=(gl_FragCoord.xy-.5*R)/R.y*2.;float hz=fb(p*2.4+vec2(T*.15,-T*.06));c+=vec3(.01,.06,.34)*hz*smoothstep(1.,.0,length(p*vec2(1.2,.9)))*min(1.,on*.8)*.55;
 float w=F/(6.95-o.z);vec2 l=vec2(p.x,p.y+o.y*w-.0)/w;
 c+=hot*(vec3(1.2,1.7,3.)*exp(-abs(l.y-.50)*16.)*smoothstep(.62,.40,abs(l.x))*2.+vec3(.25,.55,1.6)*exp(-abs(l.y-.50)*5.)*exp(-abs(l.x)*.55)*.8);
 float fire=fb(vec2(l.x*3.4,l.y*1.3-T*3.2));c+=hot*vec3(2.4,.75,.16)*smoothstep(.38,.75,fire+.32-abs(l.x)*.62-(l.y-.5)*.20)*step(.5,l.y)*smoothstep(.5,.62,l.y);
 gl_FragColor=pack(c);}"""
    /** Videos: a play sign of liquid metal between reels of film. */
    const val GEMS = """uniform float wet,back;
float map(vec3 p){float d=play(p.xy,1.06,.36);float in_=clamp(-d/.52,0.,1.);float thick=.16+.30*sqrt(in_*(2.-in_));vec2 q=vec2(max(d+.10,0.),max(abs(p.z)-thick+.10,0.));return (length(q)-.10+min(max(d+.10,abs(p.z)-thick+.10),0.))*.72;}
float skin(vec3 p){vec2 u=p.xy*rot(.35);u.x+=.16*sin(u.y*2.3+T*.7);float a=ns(vec2(u.x*3.1,u.y*.8+T*.25)),b=ns(vec2(u.x*6.3+4.,u.y*1.5-T*.2));return a*.8+b*.30;}
uniform float come;
void main(){vec2 f=gl_FragCoord.xy;vec3 d=ray(f),o=E;
 vec3 q0=-o*M;vec2 z=(f-.5*R)/R.y*2.-q0.xy/q0.z*F;float an=atan(z.y,z.x),l=length(z);
 vec3 c=mix(vec3(.02,.17,1.05),vec3(.004,.010,.12),smoothstep(0.,1.05,l));c+=vec3(.05,.34,1.5)*pow(ns(vec2(an*5.+T*.25,2.)),3.)*exp(-l*1.5)*1.5+vec3(1.5,.62,.16)*pow(ns(vec2(an*8.-T*.35,7.)),5.)*exp(-l*1.7)*1.7;
 float t=.0,h=1.;for(int i=0;i<64;i++){h=map(o+d*t);if(h<.0012||t>12.)break;t+=h;}bool hit=h<.02&&t<12.;
 float g=come*come*(3.-2.*come),k;vec4 b;
 b=belt(o,d,mix(9.,3.5,g),.50,15.,vec2(.95,-.55),T*.40,1.,1.,k);c=mix(c,b.rgb*.55,b.a);
 b=belt(o,d,mix(7.,2.62,g),.40,13.,vec2(-.72,.42),-T*.62,1.,1.,k);c=mix(c,b.rgb*.75,b.a);
 b=belt(o,d,mix(5.,1.86,g),.31,11.,vec2(.55,.30),T*.85,1.,1.,k);c=mix(c,b.rgb*.9,b.a);
 if(hit){vec3 p=o+d*t;vec2 e=vec2(.004,0.);vec3 n=normalize(vec3(map(p+e.xyy)-map(p-e.xyy),map(p+e.yxy)-map(p-e.yxy),map(p+e.yyx)-map(p-e.yyx)));
  float k=.012,a=skin(p);n=normalize(n-vec3(skin(p+vec3(k,0.,0.))-a,skin(p+vec3(0.,k,0.))-a,0.)/k*.21*wet);
  float D=play(p.xy,1.06,.36);vec3 r=reflect(d,n);r.xz*=rot(.55*sin(T*.55)+.2);float v=max(0.,-dot(n,d));
  vec3 q=env(r);float film=v*1.5+a*.7+.1;vec3 w=mix(vec3(1.),1.25*hue(film),.42);c=q*w*1.25+vec3(.010,.05,.30)*(1.-v);
  float rt;vec4 m=belt(p,r,1.86,.31,11.,vec2(.55,.30),T*.85,1.,1.,rt);c=mix(c,m.rgb*w,m.a*.85);m=belt(p,r,2.62,.40,13.,vec2(-.72,.42),-T*.62,1.,1.,rt);c=mix(c,m.rgb*w,m.a*.75);
  c+=vec3(.25,.55,1.6)*pow(1.-v,4.)*.9;
  float g=abs(D+.235);if(p.z<0.){float in_=smoothstep(.045,.034,g);vec3 gn=normalize(n+vec3(normalize(p.xy+.001)*sign(D+.235)*-.8,0.)*smoothstep(.0,.04,g));c=mix(c,env(reflect(d,gn))*vec3(1.7,.88,.27)+vec3(.12,.06,.01),in_);c*=1.-.75*smoothstep(.012,.0,abs(g-.042));}}
 b=belt(o,d,mix(5.,1.86,g),.31,11.,vec2(.55,.30),T*.85,-1.,1.,k);c=mix(c,b.rgb,b.a);
 b=belt(o,d,mix(7.,2.62,g),.40,13.,vec2(-.72,.42),-T*.62,-1.,1.,k);c=mix(c,b.rgb,b.a);
 b=belt(o,d,mix(9.,3.5,g),.50,15.,vec2(.95,-.55),T*.40,-1.,1.,k);c=mix(c,b.rgb,b.a);
 gl_FragColor=pack(c);}"""
    /** Shorts: columns of tall screens, moved on by one swipe after another. sc: how many have gone by; vel: how fast; ping: the landing. */
    const val SWIPES = """uniform float sc,vel,ping;
float ext(float d,float z,float h,float r){vec2 q=vec2(d+r,abs(z)-h+r);return length(max(q,0.))+min(max(q.x,q.y),0.)-r;}
vec3 rose(vec3 d){vec3 e=env(d);return vec3(e.r*1.15+e.b*.50,e.g*.34+e.r*.12,e.b*.48+e.r*.34)+vec3(.10,.008,.06);}
vec3 cell(vec3 p,out vec2 id){float i=clamp(floor(p.x/1.80+.5),-2.,2.);vec3 q=p;q.x-=i*1.80;q.z+=i*i*.55*(abs(i)<1.5?1.:.7);q.xz*=rot(-i*.42);
 float y=p.y+(abs(i)<.5?sc*2.75:-sc*1.4+i*.95);float j=floor(y/2.75+.5);q.y=y-j*2.75;q.yz*=rot(vel*(abs(i)<.5?.20:-.10));id=vec2(i,j);return q;}
float map(vec3 p){vec2 id;vec3 q=cell(p,id);return min(ext(box(q.xy,vec2(.74,1.27),.18),q.z,.075,.035),.5)*.8;}
vec3 tall(vec2 id,vec2 u){float a=h2(id*1.3+2.1),k=mod(id.y+id.x*2.+20.,5.);vec3 c;float y=u.y/1.27,x=u.x/.74;
 if(k<1.){ 
  c=mix(vec3(1.7,.50,.12),vec3(.45,.05,.75),smoothstep(-.4,.9,y));float l=length(u-vec2(.12,.12));c+=vec3(1.6,.75,.25)*smoothstep(.33,.315,l)+vec3(1.1,.25,.2)*exp(-l*2.4);
  for(int i=0;i<3;i++){float f=float(i),g=u.x*(4.5-f)+f*7.3+a*9.,hh=-.62+.55*h1(floor(g)+f*13.)-f*.20+.2;float in_=step(u.y,hh);vec2 w=vec2(fract(g)*4.,u.y*13.);c=mix(c,mix(vec3(.30,.03,.32),vec3(.03,.006,.09),f*.5)+vec3(2.,1.1,.35)*step(.62,h2(floor(w)+f*3.+floor(g)))*step(.25,fract(w.x))*step(.35,fract(w.y))*(.35+.35*f),in_);}}
 else if(k<2.){ 
  vec2 q=u*1.3;q+=.45*vec2(fb(q*1.4+T*.25+a*9.),fb(q*1.4-T*.2+4.));float w=q.y*1.6+q.x*.7+.4*sin(q.x*2.+T*.6);float n=fract(w*1.6);c=mix(vec3(1.9,.10,.45),vec3(1.9,.85,.10),smoothstep(.1,.5,n));c=mix(c,vec3(.10,.55,1.7),smoothstep(.5,.75,n));c=mix(c,vec3(1.9,.10,.45),smoothstep(.85,1.,n));c*=.55+.6*n;}
 else if(k<3.){ 
  c=vec3(.05,.01,.16);for(int i=0;i<5;i++){float f=float(i);vec2 p=u-vec2((f-2.)*.30,1.35);p*=rot((f-2.)*.22+.30*sin(T*1.6+f*2.));c+=pow(hue(f*.17+.8),vec3(2.))*smoothstep(.05-.17*p.y,.0,abs(p.x))*step(p.y,0.)*exp(p.y*.55)*1.3;}
  c+=vec3(1.5,.5,1.3)*exp(-abs(u.y+.42)*7.)*.6;float g=u.x*6.+a*5.,cr=-.72+.10*h1(floor(g))+.07*sqrt(max(0.,1.-pow(fract(g)*2.-1.,2.)))+.04*sin(T*7.+floor(g)*2.);c=mix(c,vec3(.012,.003,.03),step(u.y,cr));}
 else if(k<4.){ 
  c=mix(vec3(.01,.10,.42),vec3(.05,1.0,1.15),smoothstep(-1.,1.,y));c+=vec3(.6,1.5,1.4)*pow(ns(vec2(u.x*5.+u.y*1.2+T*.5,T*.4)),4.)*smoothstep(-.7,1.,y)*1.4;for(int i=0;i<6;i++){float f=float(i);vec2 p=u-vec2((h1(f+a*7.)-.5)*1.2,mod(h1(f+3.)*2.6+T*(.3+.2*h1(f)),2.6)-1.3);float r=.05+.09*h1(f+8.),l=length(p);c+=vec3(1.1,1.7,1.8)*smoothstep(.018,.0,abs(l-r))+vec3(.2,.5,.5)*smoothstep(r,0.,l)*.5;}}
 else{ 
  float hz=.18;if(u.y>hz){c=mix(vec3(1.3,.20,.55),vec3(.06,.02,.30),smoothstep(hz,1.2,u.y));c+=vec3(1.9,.9,.5)*exp(-length(u-vec2(0.,hz))*4.);}else{float z=1./(hz-u.y+.02),q=u.x*z;c=vec3(.03,.008,.07);c+=vec3(1.9,.15,.75)*smoothstep(.05,.0,abs(abs(q)-.75))*1.2+vec3(.12,1.2,1.9)*smoothstep(.05,.0,abs(abs(q)-1.55))+vec3(2.,1.8,1.4)*smoothstep(.045,.0,abs(q))*step(.45,fract(z*1.1+T*5.));c*=smoothstep(28.,3.,z);}}
 c*=1.-.45*smoothstep(-.2,-1.,y);for(int i=0;i<4;i++){float l=length(u-vec2(.55,-.10-float(i)*.235));c=mix(c,vec3(2.4),smoothstep(.066,.058,l)*.9);c=mix(c,vec3(1.6,.12,.35),smoothstep(.034,.028,l)*(i==0?1.:0.));}
 c=mix(c,vec3(2.3),smoothstep(.006,-.006,min(box(u-vec2(-.22,-.90),vec2(.34,.030),.03),box(u-vec2(-.32,-1.01),vec2(.24,.022),.022)))*.85);return c;}
void main(){vec3 d=ray(gl_FragCoord.xy),o=E;vec2 p=(gl_FragCoord.xy-.5*R)/R.y*2.;
 float y=d.y;vec3 c=mix(vec3(1.7,.36,.10),vec3(.95,.045,.42),smoothstep(-.55,-.05,y));c=mix(c,vec3(.10,.004,.30),smoothstep(-.22,.42,y));c*=.40;
 float an=atan(d.x,d.z);c+=vec3(1.8,.55,.75)*pow(ns(vec2(an*34.,y*1.2+sc*1.6+T*.3)),9.)*(1.2+3.*abs(vel))+vec3(.7,.2,1.5)*pow(ns(vec2(an*70.,y*1.7+sc*2.6)),10.)*(1.+4.*abs(vel));
 {float l=length(vec2(d.x*.9,d.y+.06));c+=vec3(2.6,.70,.50)*exp(-l*5.)*.75+vec3(1.6,.10,.8)*exp(-l*2.2)*.40;}
 float t=1.,h=1.;for(int i=0;i<76;i++){h=map(o+d*t);if(h<.0014||t>13.)break;t+=h;}
 if(h<.02&&t<13.){vec3 P=o+d*t;vec2 id,e=vec2(.002,0.),x;vec3 q=cell(P,id),n=normalize(vec3(map(P+e.xyy)-map(P-e.xyy),map(P+e.yxy)-map(P-e.yxy),map(P+e.yyx)-map(P-e.yyx))),r=reflect(d,n);float v=max(0.,-dot(n,d)),D=box(q.xy,vec2(.74,1.27),.18),mid=step(abs(id.x),.5);
  vec3 g=rose(r)*vec3(1.25,.95,.75)+vec3(.12,.02,.05);g+=vec3(1.6,.5,.7)*pow(1.-v,4.);
  vec3 f=tall(id,q.xy)*mix(.60,1.18,mid)+rose(r)*.10;f+=vec3(1.5,1.1,1.3)*smoothstep(.10,.0,abs(q.x*.8+q.y*.5-1.7+ping*3.6))*.35*mid;
  f=mix(f,vec3(3.,1.5,2.),smoothstep(-.075,-.055,D));c=mix(g,f,smoothstep(-.050,-.056,D)*step(q.z,0.));
  c=mix(c,vec3(.26,.008,.24),1.-exp(-max(0.,t-5.)*.20));}
 else t=40.;
 for(int k=0;k<2;k++){float a=dot(d.xz,d.xz),b=dot(o.xz,d.xz),q=b*b-a*(dot(o.xz,o.xz)-1.44);if(q<0.)break;float z=(-b+(k==0?1.:-1.)*sqrt(q))/a;if(z>t)continue;vec3 P=o+d*z;float w=fract(atan(P.x,P.z)/3.14159+P.y*.36+sc*.9-T*.55),g=abs(w-.5),n=.35+.65*ns(vec2(P.y*1.3-T*2.,atan(P.x,P.z)));c+=(vec3(3.6,2.2,2.6)*smoothstep(.030,.0,g)+vec3(2.6,.35,1.1)*exp(-g*17.))*n*(k==0?.35:.85);}
 {vec3 z=(vec3(0.)-o)*M;vec2 k=p-z.xy/z.z*F;float D=box(k,vec2(.74,1.27)/z.z*F,.18/z.z*F);c+=vec3(2.,.45,.9)*exp(-abs(D-ping*.75-.08)*26.)*(1.-ping)*ping*2.6;}
 c*=1.-.42*smoothstep(-.35,-1.,p.y);gl_FragColor=pack(c);}"""
    /** Live: rings of gold round a lens. leaf: how far it is open; up: how high the crystal is. */
    const val RINGS = """uniform float leaf,up,spin;
float ico(vec3 p,float r){p=abs(p);float a=dot(p,vec3(.57735)),b=dot(p,vec3(0.,.35682,.93417)),c=dot(p,vec3(.35682,.93417,0.)),e=dot(p,vec3(.93417,0.,.35682));return max(max(a,b),max(c,e))-r;}
float band(vec2 q,vec2 c,vec2 b,float r){return box(q-c,b,r);}
vec2 low(vec2 a,vec2 b){return a.x<b.x?a:b;}
vec3 turned(vec3 p){p.y-=-.55+up*1.45;p.xz*=rot(T*.9);p.xy*=rot(.4+T*.35);return p;}
vec2 map(vec3 p){float r=length(p.xz);float a=atan(p.x,p.z);vec2 q=vec2(r,p.y);
 vec2 m=vec2(band(q,vec2(1.07,.08),vec2(.075,.15),.03),1.);
 m=low(m,vec2(band(q,vec2(1.235,-.02),vec2(.05,.08),.02),2.));
 m=low(m,vec2(band(q,vec2(1.42,.05-.02*sin(a*1.)),vec2(.10,.07),.035),1.));
 float n=84.,ta=(fract((a+spin)*n/6.28318)-.5)*6.28318/n*r;
 m=low(m,vec2(max(band(q,vec2(1.82,.07+(r-1.82)*.35),vec2(.25,.055),.015),abs(ta)-.034)*.75,1.));
 m=low(m,vec2(band(q,vec2(1.82,-.05+(r-1.82)*.30),vec2(.27,.03),.02),2.));
 m=low(m,vec2(band(q,vec2(2.22,.20),vec2(.09,.20),.05),1.));
 float n2=150.,tb=(fract((a-spin*.6)*n2/6.28318)-.5)*6.28318/n2*r;
 m=low(m,vec2(max(band(q,vec2(2.62,.42),vec2(.24,.04),.01),abs(tb)-.028)*.75,1.));
 m=low(m,vec2(band(q,vec2(2.62,.34),vec2(.26,.03),.02),2.));
 m=low(m,vec2(band(q,vec2(3.05,.62),vec2(.12,.28),.05),1.));
 m=low(m,vec2(p.y+.16,3.));
 vec3 w=p-vec3(0.,.55,0.);w.xy*=rot(.38);w.yz*=rot(.25+.2*sin(T));m=low(m,vec2(length(vec2(length(w.xz)-1.34,w.y))-.019,4.));
 w=p-vec3(0.,.65,0.);w.xy*=rot(-.5+.2*sin(T*.7));w.yz*=rot(-.3);m=low(m,vec2(length(vec2(length(w.xz)-1.62,w.y))-.015,4.));
 m=low(m,vec2(ico(turned(p),.50)*.9,5.));
 return m;}
vec3 nor(vec3 p){vec2 e=vec2(1.,-1.)*.0015;return normalize(e.xyy*map(p+e.xyy).x+e.yyx*map(p+e.yyx).x+e.yxy*map(p+e.yxy).x+e.xxx*map(p+e.xxx).x);}
void main(){vec3 d=ray(gl_FragCoord.xy),o=E;float t=0.;vec2 h=vec2(1.);for(int i=0;i<90;i++){h=map(o+d*t);if(h.x<.0012*max(1.,t*.6)||t>14.)break;t+=h.x*.92;}
 vec3 c=vec3(.004,.02,.40)+vec3(.01,.08,.75)*smoothstep(-.2,.6,d.y+.2*d.x);
 if(t<14.){vec3 p=o+d*t,n=nor(p),r=reflect(d,n);float v=max(0.,-dot(n,d)),rr=length(p.xz);
  vec3 toL=vec3(0.,.1+up*.85,0.)-p;float near=exp(-length(toL)*1.15)*max(0.,.25+dot(n,normalize(toL)));
  float ao=clamp(map(p+n*.12).x/.12,.0,1.)*.6+.4;ao*=clamp(map(p+n*.35).x/.35,.0,1.)*.5+.5;
  vec3 rr3=r;rr3.xz*=rot(.8+.35*sin(T*.6));
  if(h.y<1.5){c=env(rr3)*vec3(1.55,.80,.24)+vec3(.30,.13,.025)*(.35+.65*max(0.,n.y));c+=vec3(1.4,.80,.36)*pow(1.-v,4.)*.5;c+=vec3(.55,1.05,2.6)*near*.75;c*=ao;}
  else if(h.y<2.5){c=vec3(.004,.014,.09)+env(rr3)*vec3(.14,.24,.55)*.8+vec3(.10,.45,2.2)*near*.9;c+=vec3(.05,.26,1.2)*smoothstep(.02,.0,abs(fract(rr*9.)-.5)-.10)*.22;c*=ao;}
  else if(h.y<3.5){ 
   if(rr<1.02){float N=9.,op=.06+.92*leaf,best=-9.,id=0.;for(int i=0;i<9;i++){float a=float(i)/N*6.28318+leaf*1.25+.2;vec2 q=p.xz*rot(a);float w=q.x-op;if(w>best){best=w;id=float(i);}}
    if(best>0.){float a=id/N*6.28318+leaf*1.25+.2;vec3 m=normalize(vec3(.28*cos(a),1.,-.28*sin(a)));vec3 g=reflect(d,m);c=env(g)*vec3(.62,.80,1.25)*.55+vec3(.01,.035,.16);c+=vec3(1.5,2.2,3.6)*exp(-best*22.)*(.25+leaf);c+=vec3(.2,.6,1.9)*exp(-best*3.5)*.6*leaf;c+=vec3(1.4,.85,.4)*smoothstep(.02,.0,1.02-rr);}
    else c=vec3(.35,1.05,3.4)*(.35+.75*leaf)*(1.+.35*sin(rr*34.-T*9.));}
   else c=vec3(.002,.008,.05)+env(rr3)*vec3(.05,.10,.28);}
  else if(h.y<4.5)c=vec3(2.,2.3,2.8)*(.35+1.4*pow(abs(dot(n,normalize(vec3(.4,.8,-.4)))),6.));
  else{ 
   float f=dot(n,normalize(vec3(-.35,.75,-.55)));vec3 g=refract(d,n,.72);float in_=ns(vec2(dot(g,vec3(3.1,1.7,2.3)),dot(g,vec3(-1.2,2.9,.7)))*2.4);vec3 L=turned(p+g*.35);float edge=abs(ico(L,.30));
   c=mix(vec3(.015,.10,.75),vec3(.95,1.25,1.8),smoothstep(-.2,1.,f))*(.25+1.0*in_);c+=env(r)*.60;c+=pow(hue(in_*1.6+f*.7),vec3(2.))*.50;c+=vec3(1.2,1.6,2.4)*exp(-edge*30.)*.45;c+=vec3(.4,.8,1.8)*pow(1.-v,3.);c*=.62+.5*up;}
  if(h.y<4.5&&up>0.){float w=fract(rr*.42-T*1.05),k=exp(-w*9.)+exp(-(1.-w)*40.);c+=mix(vec3(3.2,.30,.22),vec3(3.,1.1,.3),fract(rr*1.7))*k*step(1.02,rr)*up*(h.y<1.5?1.05:.6)*exp(-rr*.22);}
  c=mix(c,vec3(.01,.05,.6),1.-exp(-max(0.,t-5.)*.16));}
 {vec3 k=(vec3(0.,-.55+up*1.45+.30,0.)-o)*M;vec2 z=(gl_FragCoord.xy-.5*R)/R.y*2.-k.xy/k.z*F;float a=atan(z.y,z.x),l=length(z);float n=pow(ns(vec2(a*6.+T*.5,1.)),4.)+.6*pow(ns(vec2(a*15.-T*.8,5.)),6.);c+=pow(hue(a*.55+l*.6+T*.1),vec3(1.7))*n*exp(-l*1.6)*smoothstep(.10,.32,l)*up*2.3;}
 {vec3 a=vec3(0.,1.,0.);float b=dot(d,a),k=dot(d,o),q=dot(a,o);float dn=1.-b*b;float tc=max(0.,(b*q-k)/max(dn,1e-3));if(tc<t){vec3 P=o+d*tc;float hh=max(0.,P.y),r=length(P.xz);float w=.42+hh*.34;c+=vec3(.05,.30,1.4)*smoothstep(w,.0,r)*exp(-hh*.62)*step(-.1,P.y)*leaf*.95*(.8+.2*ns(vec2(atan(P.x,P.z)*6.,T)));}}
 gl_FragColor=pack(c);}"""
    /** Gates of gold in the shape of the sign. */
    const val FLIGHT = """uniform float near;
float ext(float d,float z,float h,float r){vec2 q=vec2(d+r,abs(z)-h+r);return length(max(q,0.))+min(max(q.x,q.y),0.)-r;}
vec2 map(vec3 p){float i=floor(p.z/1.9+.5);vec3 q=p;q.z-=i*1.9;q.xy*=rot(i*.30+T*.25);float D=play(q.xy,1.92,.62);
 float a=ext(abs(D+.02)-.105,q.z,.15,.035),b=ext(abs(D-.36)-.05,q.z,.34,.03),l=length(vec2(D+.175,q.z))-.022;
 float m=min(a,b);float n=atan(q.y,q.x)*22.;m=min(m,max(ext(abs(D-.21)-.09,q.z,.05,.01),(abs(fract(n)-.5)-.24)*.09));vec2 r=m<l?vec2(m,1.):vec2(l,2.);r.x=min(r.x,.6);return r;}
void main(){vec3 d=ray(gl_FragCoord.xy),o=E;float t=.05,gl=0.;vec2 h=vec2(1.);for(int i=0;i<84;i++){vec3 p=o+d*t;h=map(p);if(h.y>1.5)gl+=.012/(.02+h.x*h.x*40.)*exp(-t*.10);if(h.x<.0016*max(1.,t*.5)||t>26.)break;t+=h.x*.72;}
 float l=length(d.xy),an=atan(d.y,d.x);vec3 far=vec3(1.6,2.1,3.4)*exp(-l*mix(13.,3.0,near))*(1.+2.*near)+vec3(.02,.12,.85)*exp(-l*2.6)+vec3(.5,.04,.6)*exp(-l*4.4)*.5+vec3(.002,.004,.03);far+=vec3(.5,.9,2.2)*pow(ns(vec2(an*16.,T*2.)),6.)*exp(-l*1.8)*2.;
 vec3 c=far;float i=floor((o.z+d.z*t)/1.9+.5);float w3=mod(i,3.);vec3 tone=w3<1.?vec3(.05,.42,2.2):w3<2.?vec3(1.0,.08,1.7):vec3(2.2,.16,.55);
 if(t<26.){vec3 p=o+d*t;vec2 e=vec2(.002,0.);vec3 n=normalize(vec3(map(p+e.xyy).x-map(p-e.xyy).x,map(p+e.yxy).x-map(p-e.yxy).x,map(p+e.yyx).x-map(p-e.yyx).x)),r=reflect(d,n);r.xz*=rot(.4*sin(p.z));
  if(h.y<1.5){c=env(r)*vec3(1.55,.80,.24)+vec3(.30,.13,.025);c*=.62;c+=tone*1.1*pow(max(0.,dot(n.xy,-normalize(p.xy))),2.)+far*.10*max(0.,-n.z);}else c=tone*2.0+.35;
  c=mix(far*.55,c,exp(-t*.10));}
 c+=tone*gl*.018;gl_FragColor=pack(c);}"""
    /** The hall. A: the gold sign; slab: how white the screen is; got: the screen is there; burst: seconds since. */
    const val STAGE = """uniform vec4 A;uniform float turn,slab,got,burst,glow,wing;uniform sampler2D W;
vec2 low(vec2 a,vec2 b){return a.x<b.x?a:b;}
float ext(float d,float z,float h,float r){vec2 q=vec2(d+r,abs(z)-h+r);return length(max(q,0.))+min(max(q.x,q.y),0.)-r;}
#define S vec3(0.,2.12-(1.-got)*2.9,-.75)
vec2 map(vec3 p){float r=length(p.xz);
 vec2 m=vec2(p.y,1.);
 float st=min(min(box(vec2(r,p.y),vec2(2.05,.13),.02),box(vec2(r,p.y),vec2(1.72,.28),.02)),box(vec2(r,p.y),vec2(1.38,.43),.02));m=low(m,vec2(st,2.));
 float tr=min(min(length(vec2(r-2.05,p.y-.13)),length(vec2(r-1.72,p.y-.28))),length(vec2(r-1.38,p.y-.43)))-.018;m=low(m,vec2(tr,3.));
 vec3 q=p-vec3(0.,2.12,1.35);float R1=length(q.xy),a=atan(q.x,q.y);m=low(m,vec2(box(vec2(R1-1.98,q.z),vec2(.10,.20),.04),3.));m=low(m,vec2(box(vec2(R1-1.42,q.z-.05),vec2(.045,.12),.02),3.));
 float n=96.,ta=(fract((a+T*.10)*n/6.28318)-.5)*6.28318/n*R1;m=low(m,vec2(max(box(vec2(R1-1.70,q.z-.05),vec2(.20,.05),.01),abs(ta)-.022)*.7,3.));
 m=low(m,vec2(ext(R1-2.4,q.z-.35,.05,.02),4.));
 vec3 w=p-vec3(0.,.92,.35);w.xy*=rot(.36+.05*sin(T*.5));w.yz*=rot(.16);m=low(m,vec2(box(vec2(length(w.xz)-2.52,w.y),vec2(.028,.13),.02),3.));
 w=p-vec3(0.,.92,.35);w.xy*=rot(-.36-.05*sin(T*.5));w.yz*=rot(.16);m=low(m,vec2(box(vec2(length(w.xz)-2.72,w.y),vec2(.028,.13),.02),3.));
 if(A.w>.01){q=(p-A.xyz)/A.w;q.xz*=rot(turn);float D=play(q.xy,1.0,.26),H=play(q.xy,.52,.12);float g=ext(D,q.z,.20,.05);g=max(g,-ext(H,q.z+.20,.10,.02));m=low(m,vec2(g*A.w,5.));}
 if(got>.01){q=p-S;q.xz*=rot(turn);float D=box(q.xy,vec2(1.46,.98),.33);float g=ext(D,q.z,.17,.06);g=max(g,-ext(D+.13,q.z+.17,.05,.02));m=low(m,vec2(g,D>-.125?6.:7.));}
 return m;}
vec3 nor(vec3 p){vec2 e=vec2(1.,-1.)*.0018;return normalize(e.xyy*map(p+e.xyy).x+e.yyx*map(p+e.yyx).x+e.yxy*map(p+e.yxy).x+e.xxx*map(p+e.xxx).x);}
vec3 hall(vec3 o,vec3 d){float a=dot(d.xz,d.xz),b=dot(o.xz,d.xz),c=dot(o.xz,o.xz)-121.,t=(-b+sqrt(max(0.,b*b-a*c)))/a;vec3 P=o+d*t;float an=atan(P.x,P.z);
 vec3 k=mix(vec3(.004,.012,.11),vec3(.006,.03,.30),smoothstep(0.,7.,P.y))*(.55+.45*glow);
 float y=P.y-1.1*(1.-cos(an*1.6))*1.2;
 for(int i=0;i<3;i++){float f=float(i),e=y-(2.1+f*2.65);k+=vec3(.04,.24,1.3)*smoothstep(.05,.0,abs(e))*.8*glow;k*=1.-.45*smoothstep(.0,.9,e)*smoothstep(1.3,.9,e);}
 vec2 g=vec2(an*46.,y*3.4),id=floor(g);float s1=h2(id);vec2 u=fract(g)-.5+.5*(vec2(h2(id+2.),h2(id+5.))-.5);k+=mix(vec3(.25,.55,1.7),vec3(2.4,1.15,.35),step(.68,h2(id+7.)))*step(.62,s1)*smoothstep(.22,.05,length(u*vec2(1.,1.)))*(.25+.75*pow(.5+.5*sin(T*(2.+5.*s1)+s1*60.),6.))*.55*glow;
 float e=(y-5.75)/1.0;if(abs(e)<.5){vec2 z=vec2(fract(an*1.15+T*.035),e+.5);vec3 txt=texture2D(W,z).rgb;k=mix(vec3(.01,.10,.75),vec3(1.7,2.1,3.),txt.r)*(.4+.8*glow);}
 for(int i=0;i<2;i++){float f=float(i);float yy=abs(y-9.2-f*2.),xx=abs(fract(an*3.2+f*.5)-.5);k+=vec3(1.3,1.7,2.8)*smoothstep(.30,.10,yy)*smoothstep(.22,.16,xx)*(.6+.4*step(.5,fract(an*3.2*7.)))*glow;k+=vec3(.12,.30,1.)*exp(-yy*1.6)*exp(-xx*3.)*.5*glow;}
 return k;}
vec3 shade(vec3 o,vec3 d,float t,float id,out float gloss){vec3 p=o+d*t,n=nor(p);if(id>4.5&&id<5.5){vec3 q=(p-A.xyz)/A.w;n=normalize(n+vec3(q.x*.42+.10*sin(q.y*2.6+T*2.),q.y*.42,0.));}vec3 r=reflect(d,n);float v=max(0.,-dot(n,d));gloss=0.;vec3 c;
 float ao=clamp(map(p+n*.18).x/.18,0.,1.)*.55+.45;vec3 rr=r;rr.xz*=rot(.35*sin(T*.5));
 vec3 toS=S-p;float lit=slab*1.9*exp(-length(toS)*.55)*max(0.,.3+dot(n,normalize(toS)));
 if(id<1.5){float car=smoothstep(.72,.68,abs(p.x))*step(p.z,-1.2);float ln=smoothstep(.03,.0,abs(abs(p.x)-.70))*step(p.z,-1.2);c=vec3(.004,.010,.06)+vec3(.006,.06,.62)*car*(.55+.25*sin(p.z*5.+T*3.))*smoothstep(-6.6,-2.6,p.z)+vec3(.8,.38,.10)*ln*smoothstep(-6.2,-3.,p.z);c+=vec3(.012,.05,.35)*exp(-abs(length(p.xz)-3.2)*2.)*glow;c+=vec3(.3,.7,2.)*lit*.4;gloss=.42*(1.-.5*car);}
 else if(id<2.5){float g=smoothstep(.06,.0,abs(fract(atan(p.x,p.z)*9.)-.5)-.42);c=vec3(.008,.02,.12)+env(rr)*vec3(.16,.22,.5)+vec3(.02,.16,1.1)*g*.0;float car=smoothstep(.60,.57,abs(p.x))*step(p.z,0.);c=mix(c,vec3(.015,.12,.95),car);c+=vec3(.4,.9,2.4)*lit*.5;}
 else if(id<3.5||(id>4.5&&id<6.5)){c=env(rr)*vec3(1.55,.80,.24)+vec3(.32,.14,.026)*(.4+.6*max(0.,n.y));c+=vec3(1.3,.75,.36)*pow(1.-v,4.)*.5;c+=vec3(.7,1.1,2.3)*lit;if(id>5.5)c=mix(c,vec3(2.2,3.1,4.6),slab);}
 else if(id<4.5)c=vec3(.015,.09,.75)*(.6+.6*glow)+env(rr)*.12;
 else{vec3 q=p-S;q.xz*=rot(turn);vec2 u=q.xy; 
  vec3 bg=mix(vec3(.008,.05,.42),vec3(.03,.36,1.25),smoothstep(-.8,.8,u.y+.35*u.x));float f=fb(u*1.5+vec2(T*.16,-T*.1));float g1=.5+.5*sin(u.x*1.5+u.y*1.1+T*.5+1.6*f),g2=.5+.5*sin(u.x*1.1-u.y*2.1-T*.37+2.2*f+1.);bg*=.45;bg+=vec3(.02,.22,1.05)*f*.8+vec3(.62,.03,.85)*g1*g1*.55+vec3(1.25,.30,.03)*pow(g2,4.)*.60;bg*=.30+.60*f;
  for(int i=0;i<4;i++){float k=float(i);bg+=mix(vec3(.2,.8,1.8),vec3(1.8,.9,.4),k/3.)*.010/(abs(u.y+.12-.20*sin(u.x*(1.9+k*.5)+T*(1.1+k*.25)+k*1.4))+.012)*.42;}
  float D=play(u+vec2(-.05,0.),.55,.145);bg*=1.-.55*smoothstep(.16,.0,play(u+vec2(-.05,.06),.55,.145));bg=mix(bg,vec3(3.1,3.3,3.6)*(.80+.25*u.y),smoothstep(.006,-.006,D));bg+=vec3(.35,.8,2.)*exp(-max(D,0.)*9.)*.35;
  float sw=u.x+u.y*.6-3.2+mod(burst,3.6)*2.6;bg+=vec3(.9,1.1,1.5)*smoothstep(.22,.0,abs(sw))*.5;bg+=env(r)*.10;
  c=mix(bg,vec3(3.2,3.7,4.4),slab);}
 return c*mix(1.,ao,step(id,4.5));}
vec4 blades(vec3 o,vec3 d,out float t){t=(1.9-o.z)/max(d.z,.02);vec3 P=o+d*t-vec3(0.,2.12,0.);float r=length(P.xy),a=atan(P.x,P.y);vec4 q=vec4(0.);
 for(int k=0;k<2;k++){float f=float(k),n=f<.5?26.:26.,x=a/6.28318*n+f*.5,id=floor(x+.5),u=(x-id)*2.,open=clamp(wing*1.9-abs(a)/3.1416*.9,0.,1.);open=open*open*(3.-2.*open);float top=2.2+(f<.5?1.05:2.0)*open*(1.+.05*sin(T*1.3+id)),v=(r-2.1)/max(.01,top-2.1);if(v<0.||v>1.)continue;
  float w=(f<.5?.92:.62)*(1.-v*v*.92)-abs(u);if(w<0.)continue;vec2 tg=vec2(cos(a),-sin(a));vec3 m=normalize(vec3(tg*sign(u)*.62+P.xy/r*.35*v,-1.));vec3 g=env(reflect(d,m))*vec3(1.55,.80,.24)+vec3(.26,.10,.018);g*=.45+.75*v;g=mix(g,vec3(2.6,1.7,.7),smoothstep(.05,.0,w)*.7);g+=vec3(.15,.6,2.4)*exp(-abs(v-fract(T*.45+f*.5))*14.)*.7;if(f<.5||q.a<.5)q=vec4(g,1.);if(f<.5)break;}
 return q;}
void main(){vec3 d=ray(gl_FragCoord.xy),o=E;float t=0.;vec2 h=vec2(1.);for(int i=0;i<84;i++){h=map(o+d*t);if(h.x<.0013*max(1.,t*.4)||t>15.)break;t+=h.x*.95;}
 vec3 c;float g=0.;
 if(t<15.&&h.x<.05){c=shade(o,d,t,h.y,g);vec3 p=o+d*t;
  if(g>0.){vec3 n=normalize(vec3((ns(p.xz*vec2(5.,2.))-.5)*.014,1.,0.)),r=reflect(d,n);float u=.03;vec2 k=vec2(1.);for(int i=0;i<34;i++){k=map(p+r*u);if(k.x<.004||u>8.)break;u+=k.x;}float z;vec3 q=(u<8.&&k.x<.05&&k.y>1.5)?shade(p,r,u,k.y,z):hall(p,r);c+=q*g*(.35+.65*pow(1.+dot(d,n),3.));}
  c=mix(c,hall(o,d),1.-exp(-max(0.,t-10.5)*.12));}
 else{c=hall(o,d);t=40.;}
 if(wing>0.){float k,g=1.-pow(1.-min(1.,wing),3.);vec4 b;vec3 v=o-vec3(0.,2.7,.2);
  b=belt(v,d,mix(1.,4.7,g),.62,16.,vec2(-.50,.16),-T*.35,1.,0.,k);if(k<t)c=mix(c,b.rgb*.55,b.a);
  b=blades(o,d,k);if(k<t)c=mix(c,b.rgb,b.a);
  b=belt(v,d,mix(1.,3.35,g),.40,15.,vec2(-.62,-.20),T*.45,1.,0.,k);if(k<t)c=mix(c,b.rgb*.7,b.a);
  b=belt(v,d,mix(1.,3.35,g),.40,15.,vec2(-.62,-.20),T*.45,-1.,0.,k);if(k<t)c=mix(c,b.rgb,b.a);
  b=belt(v,d,mix(1.,4.7,g),.62,16.,vec2(-.50,.16),-T*.35,-1.,0.,k);if(k<t)c=mix(c,b.rgb,b.a);}
 vec2 p=(gl_FragCoord.xy-.5*R)/R.y*2.;for(int i=0;i<6;i++){float f=float(i);vec2 a=vec2((f-2.5)*.21,1.12);float an=(f-2.5)*.17+.16*sin(T*.8+f*1.9);vec2 q=(p-a)*rot(-an);float w=.018+.075*(-q.y);c+=mix(vec3(.10,.38,1.5),vec3(.75,.42,.22),step(.5,fract(f*.5)))*smoothstep(w,.0,abs(q.x))*step(q.y,0.)*exp(q.y*1.15)*.36*glow;}
 vec3 sc=(S-o)*M;vec2 z=p-sc.xy/sc.z*F;float an=atan(z.y,z.x),l=length(z);float n1=ns(vec2(an*7.,burst*1.4)),n2=ns(vec2(an*19.+4.,burst*2.));float rays=pow(n1,5.)*2.8+pow(n2,7.)*3.5;
 float k=exp(-max(0.,burst)*2.3)*step(0.,burst);c+=vec3(.30,.80,2.6)*rays*k*exp(-l*1.0)*2.0;c+=vec3(.5,.9,2.2)*exp(-l*4.5)*slab*.35;
 float wave=l-burst*1.25;c+=vec3(.35,.75,2.2)*exp(-abs(wave)*20.)*k*.9;
 gl_FragColor=pack(c);}"""
    /** What is bright enough to glow. */
    const val PRE = """precision highp float;uniform vec2 R;uniform sampler2D S;void main(){vec2 u=gl_FragCoord.xy/R,e=.5/R;vec3 c=vec3(0.);for(int i=0;i<4;i++){vec2 o=vec2(mod(float(i),2.)*2.-1.,i<2?-1.:1.)*e;vec3 k=texture2D(S,u+o).rgb;c+=k*k*6.;}c*=.25;float l=max(c.r,max(c.g,c.b));c*=smoothstep(1.3,4.2,l);gl_FragColor=vec4(sqrt(clamp(c,0.,6.)/6.),1.);}"""
    const val BLUR = """precision highp float;uniform vec2 R,D;uniform sampler2D S;void main(){vec2 u=gl_FragCoord.xy/R;vec3 c=vec3(0.);float w=0.;for(int i=-6;i<=6;i++){float f=float(i),k=exp(-f*f*.075);vec3 q=texture2D(S,u+D*f).rgb;c+=q*q*k;w+=k;}gl_FragColor=vec4(sqrt(c/w),1.);}"""
    /** The camera: smear, glow, streaks and the colours of film. */
    const val LAST = """precision highp float;uniform vec2 R,C,V;uniform float Z,fl,T,dark,ab;uniform sampler2D S,B,G;
vec3 g(sampler2D s,vec2 u){vec3 c=texture2D(s,clamp(u,.002,.998)).rgb;return c*c*6.;}
float h2(vec2 p){return fract(sin(dot(p,vec2(12.9898,78.233)))*43758.5453);}
void main(){vec2 u=gl_FragCoord.xy/R,d=(u-C)*Z+V;float j=fract(52.9829189*fract(dot(gl_FragCoord.xy+floor(fract(T*7.)*8.)*5.588,vec2(.06711056,.00583715))));vec3 c=vec3(0.);float len=length(d*vec2(R.x/R.y,1.));
 if(len>.0015){for(int i=0;i<22;i++){c+=g(S,u-d*((float(i)+j)/22.-.5));}c/=22.;}
 else{vec2 a=(u-.5)*ab*.004;c=vec3(g(S,u-a).r,g(S,u).g,g(S,u+a).b);}
 vec3 b=g(B,u)*.55+g(G,u)*.80;vec3 st=vec3(0.);for(int i=-8;i<=8;i++){float f=float(i);st+=g(G,u+vec2(f*.055,0.))*exp(-f*f*.03);}
 c+=b*.70+st*vec3(.12,.30,.85)*.055;
 c=mix(c,vec3(3.6,4.4,5.6),fl);
 vec2 q=u-.5;c*=1.-1.25*dot(q,q);
 c*=.60;c=mix(vec3(dot(c,vec3(.25,.6,.15))),c,1.22);c=max(c,0.);c=(c*(2.51*c+.03))/(c*(2.43*c+.59)+.14);c=clamp(c,0.,1.);c=pow(c,vec3(1./2.05));
 c+=(j-.5)*.022;gl_FragColor=vec4(c*(1.-dark),1.);}"""
    /** Glass, glitter, sparks and fireworks. */
    const val BIT_PLACES = """attribute vec2 a;attribute vec2 b;attribute vec4 c;varying vec2 u;varying vec4 k;void main(){u=b;k=c;gl_Position=vec4(a,0.,1.);}"""
    const val BITS = """precision mediump float;varying vec2 u;varying vec4 k;void main(){float l=length(u);float a=u.x>5.?1.:pow(max(0.,1.-l),2.);gl_FragColor=vec4(sqrt(k.rgb/6.)*1.,a*k.a);}"""
}
