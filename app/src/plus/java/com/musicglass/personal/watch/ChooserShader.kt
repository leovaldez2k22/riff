package com.musicglass.personal.watch

/** [W] turns Watch's half into the colour Watch has ([com.musicglass.personal.tintFromBlue]). The two halves of the chooser as light trails, from the approved mockup (docs/implementation-plan-1.0-2026-12-23.md, phase 9). */
internal const val CHOOSER_SHADER = """precision highp float;uniform vec2 R,N,H;uniform float T,O,sh,F;uniform vec3 A,B;uniform mat3 W;
float h1(vec2 p){p=fract(p*vec2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}
float ns(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*f*(f*(f*6.-15.)+10.);return mix(mix(h1(i),h1(i+vec2(1,0)),f.x),mix(h1(i+vec2(0,1)),h1(i+vec2(1,1)),f.x),f.y);}
mat2 rot(float a){float c=cos(a),s=sin(a);return mat2(c,-s,s,c);}
vec3 hue(float h){return .58+.42*cos(6.2832*(h+vec3(0.,.33,.67)));}
float beat(){return pow(.5+.5*sin(T*3.4),5.);}
float rb(vec3 p,vec3 b,float r){vec3 q=abs(p)-b+r;return length(max(q,0.))+min(max(q.x,max(q.y,q.z)),0.)-r;}
float tri(vec2 p,float r){const float k=1.7320508;p.x=abs(p.x)-r;p.y+=r/k;if(p.x+k*p.y>0.)p=vec2(p.x-k*p.y,-k*p.x-p.y)/2.;p.x-=clamp(p.x,-2.*r,0.);return -length(p)*sign(p.y);}
// Nearest glowing line: distance, place along the line, colour offset.
vec3 ln(vec3 a,vec3 b){return a.x<b.x?a:b;}
float an(float y,float x){return atan(y,x)/6.2832+.5;}
vec3 wires(vec3 p,float m){
 if(m<.5){p.y-=.06;float w=p.y>0.?abs(length(p.xy)-.80):length(vec2(abs(p.x)-.80,max(-p.y-.12,0.)));
  vec3 d=vec3(length(vec2(w,abs(p.z)-.09)),clamp(atan(max(p.y,0.),p.x)/3.1416,0.,1.),.0);
  vec3 q=vec3(abs(p.x)-.80,p.y+.36,p.z);float l=length(q.yz),a=an(q.y,q.z);
  d=ln(d,vec3(length(vec2(l-.28,q.x+.17)),a,.62));d=ln(d,vec3(length(vec2(l-.38,q.x+.02)),1.-a,.86));d=ln(d,vec3(length(vec2(l-.22,q.x-.12)),a,.12));
  float i=clamp(floor(p.x/.165+.5),-2.,2.),h=.04+.27*(.5+.5*sin(T*(3.1+abs(i)*.9)+i*1.9))*(.6+.4*beat());
  return ln(d,vec3(length(vec3(p.x-i*.165,max(abs(p.y+.26)-h,0.),p.z)),-1.,.5+i*.16));}
 float r=rb(vec3(p.xy,0.),vec3(1.,.70,1.),.20),a=an(p.y,p.x);vec3 d=vec3(length(vec2(r,p.z-.13)),a,.55);d=ln(d,vec3(length(vec2(r+.09,p.z+.03)),1.-a,.72));
 float z=.34+.07*sin(T*1.7),t=tri(vec2(p.y,p.x),.27)-.09,b=an(p.y,p.x+.04);d=ln(d,vec3(length(vec2(t,p.z+z)),b,.95));d=ln(d,vec3(length(vec2(t+.02,p.z+z-.15)),1.-b,.08));
 float x=clamp(p.x,-.62,mix(-.62,.62,fract(T*.12)));return ln(d,vec3(length(vec3(p.x-x,p.y+.47,p.z+.03)),-1.,.90));}
vec4 thing(vec2 q,float m,float px){
 if(dot(q,q)>2.1)return vec4(0.);
 float tt=T,a=.50*sin(tt*.8+m*1.6),b=.16*sin(tt*1.1+m)+.06;mat2 ra=rot(a),rb2=rot(b);
 vec3 o=vec3(0.,.035*sin(tt*1.6+m*2.),-4.),d=normalize(vec3(q,4.));o.yz=rb2*o.yz;d.yz=rb2*d.yz;o.xz=ra*o.xz;d.xz=ra*d.xz;
 // Light is gathered along the way through, so the lines glow and overlap in real depth.
 float t=2.75;vec3 c=vec3(0.);float al=0.;
 for(int i=0;i<64;i++){vec3 w=wires(o+d*t,m);float st=clamp(w.x*.62,.016,.16),f=fract(T*.42+w.z-w.y),I=w.y<-.5?1.9:.62+4.2*exp(-f*4.2)+3.6*exp(-(1.-f)*(1.-f)*900.);
  vec3 h=hue(w.z+.14*sin(6.2832*w.y)+T*.05);h*=h;float g=exp(-w.x*w.x/.00075);c+=(mix(h,vec3(1.),.62*min(1.,I*.28)*g)*g*34.*I+h*(exp(-w.x*20.)*1.5+exp(-w.x*6.)*.16)*I)*st;t+=st;if(t>5.3)break;}
 return vec4(c*.80*smoothstep(2.1,1.2,dot(q,q)),.86*smoothstep(2.1,.2,dot(q,q)));
}
vec3 dust(vec2 p,float m){vec3 c=vec3(0.);for(int i=0;i<3;i++){float z=2.2+float(i)*1.5;vec2 q=p*z+vec2(sin(T*.3+float(i))*.4,-T*(.35+.12*float(i))),id=floor(q);float a=h1(id+float(i)*7.);
  if(a>.72){vec2 o=(vec2(h1(id+1.7),h1(id+9.2))-.5)*.6;float l=length(fract(q)-.5-o),w=.03+.09*h1(id+4.);c+=mix(hue(h1(id+6.)),vec3(1.),.25)*(smoothstep(w,w*.3,l)*.5+exp(-l/w*1.6)*.25)*(.5+.5*sin(T*2.+a*40.));}}return c;}
// Listen: folds of coloured silk rolling past, and rings of sound leaving the headphones on the beat.
vec3 scA(vec2 p){
 vec2 l=p-A.xy,q=l/A.z;float r=length(q);vec3 c=mix(vec3(.15,.01,.20),vec3(.72,.05,.34),exp(-dot(q,q)*.22));
 for(int i=0;i<6;i++){float f=float(i),y=l.y+1.25-f*.44+.24*sin(l.x*(1.2+f*.13)+T*(.55+f*.06)+f*1.9)+.09*sin(l.x*3.1-T*.8+f*2.3);
  vec3 k=mix(vec3(1.,.18,.46),vec3(1.,.56,.14),.5+.5*sin(f*1.7+l.x*.9+T*.3));k=mix(k,vec3(.56,.16,.98),.5+.5*sin(f*2.6+1.+T*.21));
  float e=smoothstep(-.006,.010,y);c=mix(c,c*.62+k*.30,e*exp(-max(y,0.)*2.3));c+=k*e*exp(-max(y,0.)*15.)*.62+vec3(1.,.85,.75)*exp(-abs(y)*110.)*.22;}
 for(int i=0;i<3;i++){float t=fract(T*3.4/6.2832*.5+float(i)/3.),w=r-(.75+t*2.6);c+=mix(vec3(1.,.82,.35),vec3(1.,.25,.65),t)*(exp(-abs(w)*26.)*.75+exp(-abs(w)*6.)*.16)*(1.-t)*smoothstep(0.,.12,t);}
 return c+dust(p,0.)*.8+vec3(1.,.36,.30)*exp(-r*r*1.1)*.26;}
// Watch: beams from a projector, and coloured stars rushing out at light speed.
vec3 scB(vec2 p){
 vec2 l=p-B.xy,q=l/B.z,d=normalize(q+1e-4);float r=length(q),a=atan(q.y,q.x)/6.2832+.5;vec3 c=mix(vec3(.008,.010,.11),vec3(.02,.13,.60),exp(-r*r*.20));
 float y=ns(d*2.3+vec2(T*.16,-T*.11))*ns(d*5.5+vec2(-T*.21,T*.17));c+=mix(vec3(.10,.55,1.),vec3(.62,.22,1.),ns(d*1.6-T*.12))*pow(y,1.5)*2.0*exp(-r*.40);
 c+=vec3(.35,.10,.75)*pow(ns(l*1.3+vec2(T*.12,T*.2)),3.)*.9;
 for(int i=0;i<4;i++){float n=17.+float(i)*6.,u=a*n+float(i)*.37,id=mod(floor(u),n)+float(i)*51.,x=(fract(u)-.5-(h1(vec2(id,3.))-.5)*.5)*6.2832/n*r,t=fract(T*(.20+.22*h1(vec2(id,1.)))+h1(vec2(id,2.)));
  float hd=.55+4.6*t*t,s=hd-r,w=.010+.026*t,ln=.10+1.5*t,b=s>0.?exp(-s/ln*2.6):exp(-s*s/(w*w));float ww=w*(s>0.?mix(1.,.35,min(1.,s/ln)):1.);
  c+=mix(hue(h1(vec2(id,5.))),vec3(1.),.75*exp(-abs(s)/ln*7.))*b*(exp(-x*x/(ww*ww))*1.25+exp(-abs(x)/w*.8)*.16)*smoothstep(0.,.12,t)*smoothstep(1.,.8,t);}
 return c+dust(p,1.)*.35+vec3(.10,.42,1.)*exp(-r*r*1.0)*.26;}
vec3 blend(vec3 k,vec4 o,vec2 q){
 return k*(1.-o.a)+o.rgb;
}
void main(){
 vec2 p=(gl_FragCoord.xy-.5*R)/R.x*2.;float px=2./R.x,al=dot(p,vec2(-N.y,N.x)),s=dot(p,N)-sh+(.016*sin(al*8.+T*2.1)+.011*sin(al*17.-T*3.3))*smoothstep(3.,.3,abs(sh)+(1.-O)*3.);
 float g=(1.-O)*2.75,ea=s-g,eb=-s-g,a=smoothstep(-px,px,ea),b=smoothstep(-px,px,eb);vec3 c=vec3(0.);
 if(a>0.){vec2 q=(p-A.xy)/A.z;vec4 o=thing(q,0.,px/A.z);vec3 k=scA(p);k=blend(k,o,q);c+=k*(1.+H.x*.22)*a;}
 if(b>0.){vec2 q=(p-B.xy)/B.z;vec4 o=thing(q,1.,px/B.z);vec3 k=max(W*scB(p),0.);k=blend(k,o,q);c+=k*(1.+H.y*.22)*b;}
 float e=min(abs(ea),abs(eb)),sp=.7+.5*ns(vec2(al*3.-T*1.4,T*.5));
 c+=(vec3(1.)*exp(-e*150.)*1.6+mix(vec3(1.,.35,.75),vec3(.35,.75,1.),.5+.5*sin(al*3.+T))*(exp(-e*26.)*.75+exp(-e*6.)*.22*(1.+F*4.)))*sp;
 c+=vec3(1.,.93,.98)*F*F*exp(-e*1.6)*1.2;
 c=1.-exp(-c*1.55);c+=(h1(gl_FragCoord.xy+fract(T))-.5)/220.;gl_FragColor=vec4(c,max(a,b));}"""
