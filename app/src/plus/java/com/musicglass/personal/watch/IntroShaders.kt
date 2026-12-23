package com.musicglass.personal.watch

/**
 * The intro's planet, as in its approved mockup (artifacts/prototypes/intro/v3-make.py, which these texts come from): the meteor
 * shower's sky under a camera that banks, a planet that wakes with every hit, and a crown of bars on its ring.
 */
internal object IntroShaders {
    /** The soft light, drawn small. */
    const val SOFT = MeteorShaders.COMMON + """uniform float ro;mat2 rot(float a){float c=cos(a),s=sin(a);return mat2(c,-s,s,c);}
void main(){vec2 p=(gl_FragCoord.xy-.5*R)/R.y*2.;p=rot(ro)*p;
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
    /** Stars, the planet, its ring and its crown. [lv]: how awake it is; [bt]: from 0 to 1 over each beat; [I]: where the hits are, and how long ago. */
    const val SHARP = MeteorShaders.COMMON + """uniform float st,lv,bt,up;uniform vec3 N;uniform vec4 I[4];vec3 hue(float h){return .55+.45*cos(6.2832*(h+vec3(0.,.33,.67)));}
uniform float ro;mat2 rot(float a){float c=cos(a),s=sin(a);return mat2(c,-s,s,c);}
void main(){vec2 u=gl_FragCoord.xy/R,p=(gl_FragCoord.xy-.5*R)/R.y*2.;float px=2./R.y;vec3 c=texture2D(S,u).rgb;c=c*c*3.;p=rot(ro)*p;
 if(pl>0.){vec2 v=p-vec2(-.41,1.41);
  for(int i=0;i<6;i++){float z=fract(float(i)/6.+st),s=mix(17.,1.6,z);vec2 q=v*s+float(i)*17.3,id=floor(q),f=fract(q)-.5;float a=h1(id+float(i)*3.1);
   if(a>.76){vec2 o=(vec2(h1(id+1.7),h1(id+9.2))-.5)*.7;float l=length(f-o)/s,w=(.0011+.0030*z*h1(id+4.))*(.6+z);
    vec3 k=.62+.38*cos(6.283*(h1(id+6.)+vec3(0.,.33,.67)));c+=mix(vec3(1.),k,.55)*(smoothstep(w+px,w-px*.5,l)+.22*exp(-l/w*.55))*smoothstep(0.,.25,z)*smoothstep(1.,.85,z);}}
  vec3 d=normalize(vec3(p,1.9)),L=normalize(vec3(-.80,.52,-.20));
  float b=max(0.,dot(d,C)),e=sqrt(max(0.,dot(C,C)-b*b)),aa=px*C.z*.55,hs=sqrt(max(0.,1.-e*e)),ts=b-hs;
  c+=(vec3(1.,.42,.62)*exp(-max(0.,e-1.)*6.5)*.55+vec3(.5,.25,1.)*exp(-max(0.,e-1.)*2.2)*.22)*(.35+.65*smoothstep(-1.,1.,dot(normalize(d*b-C),L)));
  float tr=dot(C,N)/dot(d,N);vec3 rp=d*tr-C;float rr=length(rp),ra=smoothstep(1.34,1.38,rr)*smoothstep(2.28,2.2,rr);
  float bd=ra>0.?.35+.65*ns(vec2(rr*21.,1.))*(.55+.45*ns(vec2(rr*74.,4.))):0.;bd*=1.-.92*smoothstep(.045,.02,abs(rr-1.86));
  vec3 rc=mix(vec3(1.,.72,.34),vec3(1.,.36,.44),smoothstep(1.4,1.7,rr));rc=mix(rc,vec3(.86,.34,1.),smoothstep(1.7,1.95,rr));rc=mix(rc,vec3(.30,.78,1.),smoothstep(1.95,2.2,rr));
  float sb=dot(rp,L),sd=length(rp-L*sb),sh=sb<0.?smoothstep(.93,1.05,sd):1.;rc*=(.10+1.25*sh)*(.75+.5*pow(max(0.,dot(normalize(rp),normalize(vec3(L.x,0.,L.z)))),4.));rc+=hue(rr*.55-T*.2)*exp(-abs(rr-1.36-bt*.95)*9.)*(1.-bt)*1.5*lv;ra*=bd*step(0.,tr);
  if(!(tr<ts&&e<1.))c=mix(c,rc,ra*.92);
  if(e<1.+aa){vec3 n=normalize(d*ts-C),X=normalize(cross(N,vec3(0.,0.,1.))),Z=cross(X,N);vec3 o=vec3(dot(n,X),dot(n,N),dot(n,Z));float lon=atan(o.x,-o.z)+T*.35,la=o.y;
   float wr=fb(vec2(lon*2.2,la*5.))-.5,bn=ns(vec2(lon*.5+wr*1.2,la*8.+wr*1.1)),b2=ns(vec2(lon*5.+wr*6.,la*30.+wr*4.));
   vec3 s=mix(vec3(.98,.36,.42),vec3(1.,.78,.50),smoothstep(.35,.7,bn));s=mix(s,vec3(.46,.13,.72),smoothstep(.5,.72,ns(vec2(la*5.+wr*.9,2.)))*.9);s=mix(s,vec3(1.,.93,.80),smoothstep(.72,.9,ns(vec2(la*13.+wr*1.2,8.)))*.7);s*=.82+.3*b2;float po=smoothstep(.80,.96,abs(la));s=mix(s,vec3(.95,.46,.47),po);
   vec2 st=vec2((lon-T*.35+.5)*1.1,(la+.28)*2.6);float sp=length(st);s=mix(s,vec3(1.,.90,.74),smoothstep(.42,.12,sp+wr*.25)*.8);
   float df=dot(n,L),lt=smoothstep(-.12,.8,df);vec3 P=n;float tq=-dot(P,N)/dot(L,N);float qr=length(P+L*tq);float rs=tq>0.?smoothstep(1.34,1.42,qr)*smoothstep(2.28,2.15,qr)*.62:0.;
   vec3 k=s*(vec3(.07,.035,.16)+vec3(1.25,1.12,1.05)*lt*(1.-rs));float fr=pow(1.-max(0.,-dot(n,d)),3.2);k+=vec3(1.,.55,.72)*fr*(.12+1.1*smoothstep(-.35,.7,df));
   k+=vec3(1.,.9,.8)*pow(max(0.,dot(reflect(d,n),L)),22.)*.22;
   float ve=abs(fract(wr*5.+la*1.4+T*.10)-.5),nt=1.-.72*lt;k+=hue(la*.55+wr*.8+T*.12)*(exp(-ve*30.)*1.7+exp(-ve*7.)*.30)*nt*(1.-po)*smoothstep(.05,.42,-dot(n,d))*lv*(.65+.6*exp(-bt*4.));
   for(int i=0;i<4;i++){float ag=I[i].w;if(ag>0.&&ag<1.6){float an=acos(clamp(dot(n,I[i].xyz),-1.,1.)),w=an-ag*2.1;vec3 q=hue(float(i)*.23+.05);
    k+=(q*exp(-abs(w)*11.)*2.4+vec3(1.)*exp(-abs(w)*42.)*1.3+q*step(w,0.)*exp(w*3.2)*.7)*exp(-ag*2.1);k+=mix(q,vec3(1.),.5)*exp(-an*8.)*exp(-ag*2.6)*3.;}}
   c=mix(c,k,smoothstep(1.+aa,1.-aa,e));}
  if(tr<ts&&e<1.)c=mix(c,rc,ra*.95);
  if(lv>.01){vec3 X=normalize(cross(N,vec3(0.,0.,1.))),Z=cross(X,N),dp=d-N*dot(d,N),cp=C-N*dot(C,N);float qa=dot(dp,dp),qb=dot(dp,cp),qd=qb*qb-qa*(dot(cp,cp)-2.4);
   if(qd>0.){qd=sqrt(qd);for(int i=0;i<2;i++){float t=(i==0?qb+qd:qb-qd)/qa;if(t<.05||(e<1.&&t>ts))continue;vec3 P=d*t-C;float h=dot(P,N),a=atan(dot(P,X),dot(P,Z))/6.2832+.5+T*.012,id=floor(a*56.),cx=(id+.5)/56.*6.2832;
    float nn=ns(vec2(cos(cx),sin(cx))*4.2+vec2(T*1.9,-T*1.3)),H=(.10+1.25*nn*nn*(.62+.6*exp(-bt*4.5)))*lv+up*.7*nn,y=(fract(a*56.)-.5)*.1739,g=length(vec2(y,h-clamp(h,.03,.03+H)));
    float w=.034,sm=px*t*.6;vec3 q=hue(id/56.*4.-T*.16);q*=q;float dim=(i==0?.62:1.)*smoothstep(.05,.9,t);
    c+=(q*1.5*smoothstep(w+sm,w-sm,g)+vec3(1.)*.42*smoothstep(w*.5+sm,w*.1,g)+q*exp(-max(0.,g-w)*15.)*.8*smoothstep(.0869,.036,abs(y)))*dim;}}}
 }
 c=1.-exp(-c*1.45);c+=(h1(gl_FragCoord.xy+fract(T))-.5)/200.;gl_FragColor=vec4(c,1.);}"""
}
