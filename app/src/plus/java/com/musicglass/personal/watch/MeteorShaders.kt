package com.musicglass.personal.watch

/** The sky of the meteor shower: a small 3D scene traced on the graphics chip, as in the approved mockup (docs/implementation-plan-1.0-2026-12-23.md, phase 9). */
internal object MeteorShaders {
    private const val COMMON = """precision highp float;uniform vec2 R;uniform float T,m,au,pl;uniform vec3 C;uniform sampler2D S;
float h1(vec2 p){p=fract(p*vec2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}
float ns(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*f*(f*(f*6.-15.)+10.);return mix(mix(h1(i),h1(i+vec2(1,0)),f.x),mix(h1(i+vec2(0,1)),h1(i+vec2(1,1)),f.x),f.y);}
float fb(vec2 p){float s=0.,a=.5;for(int i=0;i<4;i++){s+=a*ns(p);p=mat2(1.6,1.2,-1.2,1.6)*p;a*=.5;}return s;}
"""
    /** The soft light: horizon, clouds and aurora, drawn small. */
    const val SOFT = COMMON + """void main(){vec2 p=(gl_FragCoord.xy-.5*R)/R.y*2.;p.x*=m;
 float y=p.y*.5+.5;vec3 c=mix(vec3(.30,.07,.22),vec3(.10,.05,.27),smoothstep(0.,.45,y));c=mix(c,vec3(.018,.014,.075),smoothstep(.35,1.,y));
 float n=fb(p*1.7+vec2(T*.25,-T*.12)),k=fb(p*2.6-n*1.6+7.);c+=vec3(.42,.08,.36)*pow(n,2.4)*.9+vec3(.03,.22,.42)*pow(k,3.)*1.2;
 vec3 d=normalize(vec3(p.x*1.25+.12*sin(T*.7),p.y*.52+.34,1.));float j=h1(gl_FragCoord.xy*.37+fract(T));
 if(d.y>.015&&au>0.){vec3 s=vec3(0.);
  for(int i=0;i<16;i++){float f=(float(i)+j)*1.875,z=(.62+f*.021)/(d.y+.05);vec2 q=d.xz*z;q.y-=T*.55;
   float wv=ns(q*.55+vec2(T*.22,3.))*2.6,r=1.-abs(2.*ns(vec2(q.x*1.25+wv,q.y*.62+wv*.4+T*.18))-1.);r=pow(r,6.);
   r*=.25+1.15*ns(vec2(q.x*8.+wv*3.,q.y*2.+T*1.4));float g=f/30.;
   vec3 a=mix(vec3(.10,1.,.62),vec3(.10,.62,1.),smoothstep(.05,.35,g));a=mix(a,vec3(.72,.22,1.),smoothstep(.3,.65,g));a=mix(a,vec3(1.,.22,.58),smoothstep(.62,1.,g));
   s+=a*r*exp(-g*1.9)*smoothstep(0.,.08,g);}
  c+=s*1.16*au*smoothstep(.015,.16,d.y);}
 gl_FragColor=vec4(sqrt(min(c,3.)/3.),1.);}"""
    /** Stars, the planet and its ring, over [SOFT]. */
    const val SHARP = COMMON + """void main(){vec2 u=gl_FragCoord.xy/R,p=(gl_FragCoord.xy-.5*R)/R.y*2.;float px=2./R.y;vec3 c=texture2D(S,u).rgb;c=c*c*3.;p.x*=m;
 if(pl>0.){vec2 v=p-vec2(-.41,1.41);
  for(int i=0;i<6;i++){float z=fract(float(i)/6.+T*.42),s=mix(17.,1.6,z);vec2 q=v*s+float(i)*17.3,id=floor(q),f=fract(q)-.5;float a=h1(id+float(i)*3.1);
   if(a>.76){vec2 o=(vec2(h1(id+1.7),h1(id+9.2))-.5)*.7;float l=length(f-o)/s,w=(.0011+.0030*z*h1(id+4.))*(.6+z);
    vec3 k=.62+.38*cos(6.283*(h1(id+6.)+vec3(0.,.33,.67)));c+=mix(vec3(1.),k,.55)*(smoothstep(w+px,w-px*.5,l)+.22*exp(-l/w*.55))*smoothstep(0.,.25,z)*smoothstep(1.,.85,z);}}
  vec3 d=normalize(vec3(p,1.9)),L=normalize(vec3(-.80,.52,-.20)),N=normalize(vec3(.40,.90,-.32));
  float b=dot(d,C),e=sqrt(max(0.,dot(C,C)-b*b)),aa=px*C.z*.55,hs=sqrt(max(0.,1.-e*e)),ts=b-hs;
  c+=(vec3(1.,.42,.62)*exp(-max(0.,e-1.)*6.5)*.55+vec3(.5,.25,1.)*exp(-max(0.,e-1.)*2.2)*.22)*(.35+.65*smoothstep(-1.,1.,dot(normalize(d*b-C),L)));
  float tr=dot(C,N)/dot(d,N);vec3 rp=d*tr-C;float rr=length(rp),ra=smoothstep(1.34,1.38,rr)*smoothstep(2.28,2.2,rr);
  float bd=ra>0.?.35+.65*ns(vec2(rr*21.,1.))*(.55+.45*ns(vec2(rr*74.,4.))):0.;bd*=1.-.92*smoothstep(.045,.02,abs(rr-1.86));
  vec3 rc=mix(vec3(1.,.72,.34),vec3(1.,.36,.44),smoothstep(1.4,1.7,rr));rc=mix(rc,vec3(.86,.34,1.),smoothstep(1.7,1.95,rr));rc=mix(rc,vec3(.30,.78,1.),smoothstep(1.95,2.2,rr));
  float sb=dot(rp,L),sd=length(rp-L*sb),sh=sb<0.?smoothstep(.93,1.05,sd):1.;rc*=(.10+1.25*sh)*(.75+.5*pow(max(0.,dot(normalize(rp),normalize(vec3(L.x,0.,L.z)))),4.));ra*=bd*step(0.,tr);
  if(!(tr<ts&&e<1.))c=mix(c,rc,ra*.92);
  if(e<1.+aa){vec3 n=normalize(d*ts-C),X=normalize(cross(N,vec3(0.,0.,1.))),Z=cross(X,N);vec3 o=vec3(dot(n,X),dot(n,N),dot(n,Z));float lon=atan(o.x,-o.z)+T*.35,la=o.y;
   float wr=fb(vec2(lon*2.2,la*5.))-.5,bn=ns(vec2(lon*.5+wr*1.2,la*8.+wr*1.1)),b2=ns(vec2(lon*5.+wr*6.,la*30.+wr*4.));
   vec3 s=mix(vec3(.98,.36,.42),vec3(1.,.78,.50),smoothstep(.35,.7,bn));s=mix(s,vec3(.46,.13,.72),smoothstep(.5,.72,ns(vec2(la*5.+wr*.9,2.)))*.9);s=mix(s,vec3(1.,.93,.80),smoothstep(.72,.9,ns(vec2(la*13.+wr*1.2,8.)))*.7);s*=.82+.3*b2;
   vec2 st=vec2((lon-T*.35+.5)*1.1,(la+.28)*2.6);float sp=length(st);s=mix(s,vec3(1.,.90,.74),smoothstep(.42,.12,sp+wr*.25)*.8);
   float df=dot(n,L),lt=smoothstep(-.12,.8,df);vec3 P=n;float tq=-dot(P,N)/dot(L,N);float qr=length(P+L*tq);float rs=tq>0.?smoothstep(1.34,1.42,qr)*smoothstep(2.28,2.15,qr)*.62:0.;
   vec3 k=s*(vec3(.07,.035,.16)+vec3(1.25,1.12,1.05)*lt*(1.-rs));float fr=pow(1.-max(0.,-dot(n,d)),3.2);k+=vec3(1.,.55,.72)*fr*(.12+1.1*smoothstep(-.35,.7,df));
   k+=vec3(1.,.9,.8)*pow(max(0.,dot(reflect(d,n),L)),22.)*.22;c=mix(c,k,smoothstep(1.+aa,1.-aa,e));}
  if(tr<ts&&e<1.)c=mix(c,rc,ra*.95);
 }
 c=1.-exp(-c*1.45);c+=(h1(gl_FragCoord.xy+fract(T))-.5)/200.;gl_FragColor=vec4(c,1.);}"""
    const val PLAIN_VERTEX = "attribute vec2 a;void main(){gl_Position=vec4(a,0.,1.);}"

    const val PIECE_VERTEX = "attribute vec4 a;attribute vec2 u;attribute vec2 l;varying vec2 q,e;void main(){gl_Position=a;q=u;e=l;}"
    /** A piece of a page: [e] runs from -1 to 1 over it, and its corners grow round once it is loose. */
    const val PIECE = """precision highp float;varying vec2 q,e;uniform sampler2D S;uniform vec2 z;uniform float r,o,h;
void main(){vec2 d=abs(e)*z-z+r;float s=length(max(d,0.))+min(max(d.x,d.y),0.)-r;float k=r>0.?smoothstep(.8,-.8,s):1.;
 vec3 c=texture2D(S,q).rgb+h*vec3(.16,.13,.22)*(.5-.5*e.y);gl_FragColor=vec4(c,1.)*k*o;}"""

    const val LIGHT_VERTEX = "attribute vec2 a;attribute vec3 u;attribute vec4 c;attribute vec3 d;varying vec3 q;varying vec4 m;varying vec3 n;void main(){gl_Position=vec4(a,0.,1.);q=u;m=c;n=d;}"
    /** Glow, comet, ring and sparkle: q.z says which. Light only ever adds. */
    const val LIGHT = """precision highp float;varying vec3 q;varying vec4 m;varying vec3 n;uniform sampler2D S;
void main(){vec3 c=m.rgb;float v;
 if(q.z<.5){float r=length(q.xy);v=r<.22?mix(1.,.63,r/.22):r<.55?mix(.63,.165,(r-.22)/.33):mix(.165,0.,clamp((r-.55)/.45,0.,1.));}
 else if(q.z<1.5){vec3 t=texture2D(S,q.xy).rgb;c=mix(mix(n,m.rgb,t.r),vec3(1.),t.g);v=t.b;}
 else if(q.z<2.5){v=smoothstep(n.x,0.,abs(length(q.xy)-.8));}
 else v=smoothstep(1.08,.92,sqrt(abs(q.x))+sqrt(abs(q.y)));
 gl_FragColor=vec4(c*v*m.a,0.);}"""
    /** Lowers everything drawn so far, for the end, where the page below comes through. */
    const val FADE = "precision mediump float;uniform float o;void main(){gl_FragColor=vec4(o);}"
}
