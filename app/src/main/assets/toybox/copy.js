/* What each odd scene says. q is that scene's own fact block from Riff (ToyboxQuirks.kt); a scene without its block is never picked.
   Nothing here may claim more than the block says. */
const pl=(n,one,many)=>`${nf(n)} ${n==1?one:many||one+"s"}`,all=w=>w.map(x=>pl(x[0],x[1],x[2])),join=a=>a.length<2?a[0]||"":a.slice(0,-1).join(", ")+" and "+a[a.length-1],list=w=>join(w.map(x=>pl(x[0],x[1],x[2]))),times=n=>n==1?"once":n==2?"twice":`${nf(n)} times`;
const COPY={
/* words in titles */
zoo:(f,q)=>({T:["YOUR ZOO"],top:`${pl(q.n,"song")} with an animal in the title`,bot:`${list(q.w)}.`,why:"Animals counted in song titles."}),
storm:(f,q)=>({T:["BAD","WEATHER"],top:`There is weather in ${nf(q.n)} of your titles`,bot:`${list(q.w)}.`,why:"Weather words in titles."}),
lunch:(f,q)=>({T:["A FULL","MEAL"],top:"You never listen on an empty stomach",bot:`${list(q.w)}, in your titles.`,why:"Food in song titles."}),
names:(f,q)=>({T:["SO MANY",q.many.toUpperCase()],top:`Your titles call ${nf(q.n)} different people by name`,bot:`${q.c} songs call for ${q.one}.`,why:"First names in titles."}),
shout:(f,q)=>({T:["WHY ARE","WE YELLING"],top:`${nf(q.n)} songs in capital letters`,bot:`${pl(q.n,"song")} in capitals, even the sad ones.`,why:"Titles written all in capitals."}),
ask:(f,q)=>({T:[`${nf(q.n)}`,"QUESTIONS"],top:"Your titles asked",bot:`${nf(q.n)} questions. "${q.t}", for one.`,why:"Titles ending in a question mark."}),
love:(f,q)=>({T:[`LOVE ${q.love}`,`HATE ${q.hate}`],top:"Final score, words in your titles",bot:`${q.love} to ${q.hate}. A comfortable win.`,why:"Love counted against hate in titles."}),
sums:(f,q)=>({T:["IT ADDS UP",`TO ${nf(q.sum)}`],top:"Every number in your titles, summed",bot:`${nf(q.sum)} from ${nf(q.n)} numbers. The biggest is ${q.max}.`,why:"Numbers in titles, added together."}),
bones:(f,q)=>({T:["SOME","BODY"],top:"Your titles contain enough parts to build",bot:`${list(q.w)}, and no elbows.`,why:"Body parts in titles."}),
garage:(f,q)=>({T:["START THE","ENGINE"],top:`${pl(q.n,"title")} with a vehicle in`,bot:`${list(q.w)}.`,why:"Vehicles in titles."}),
longt:(f,q)=>({T:[`${nf(q.n)} WORDS`],top:"Your longest title",bot:`${nf(q.n)} words. "${q.t}".`,why:"The longest song title you played."}),
shortt:(f,q)=>({T:q.n==1?["ONE","LETTER"]:[`${nf(q.n)}`,"LETTERS"],top:"Your shortest title",bot:`${q.n} letters. "${q.t}", by ${q.by}, ${pl(q.p,"play")}.`,why:"The shortest song title you played."}),
az:(f,q)=>({T:q.n==26?["A TO Z"]:q.n==25?["ALL BUT",q.miss[0]]:[`${nf(q.n)} OF 26`],top:"Letters your artists begin with",bot:`${q.n} of 26.${q.n==26?" Every single one.":` Nobody under ${q.miss.slice(0,4).join(", ")}.`}`,why:"First letters of artist names."}),
atlas:(f,q)=>({T:[`${nf(q.n)} PLACES`],top:"Your titles went to",bot:`${q.n} places. ${join(q.w.map(x=>`${x[1]} ${times(x[0])}`))}.`,why:"Place names in titles."}),
royal:(f,q)=>({T:["HIGHLY","STRUNG"],top:"Royalty in your titles",bot:`${list(q.w)}.`,why:"Kings, queens and the rest in titles."}),
night:(f,q)=>({T:[`MOON ${q.moon}`,`SUN ${q.sun}`],top:"Final score, in your titles",bot:`${q.moon} nights, ${q.sun} days.`,why:"Moon and night against sun and day in titles."}),
broke:(f,q)=>({T:["MONEY","TALKS"],top:`${pl(q.n,"title")} with money in`,bot:`${list(q.w)}.`,why:"Money words in titles."}),
paren:(f,q)=>({T:["BRACKETS"],top:"Songs with something to add",bot:`${nf(q.n)} titles with brackets.${q.two?` ${q.two} had two sets.`:""}`,why:"Brackets in titles."}),
/* what the clock saw */
toast:(f,q)=>({T:["3:00 AM","AND AWAKE"],top:"Between three and half past",bot:`${nf(q.n)} plays between three and half past. Once, ${q.t}.`,why:"Plays between three and half past in the morning."}),
wish:(f,q)=>({T:["11:11"],top:"Make a wish",bot:`${nf(q.n)} days with a song at 11:11.`,why:"Plays at 11:11, to the minute."}),
f13:(f,q)=>({T:["FRIDAY","THE 13TH"],top:"What you played on",bot:`${nf(q.n)} plays of ${q.t} on Friday the 13th.`,why:"The most played song on every Friday the 13th."}),
moonp:(f,q)=>({T:["AROOO"],top:"What a full moon does to you",bot:`${nf(q.p)}% more music on full moons. ${nf(q.n)} checked.`,why:"Daily minutes compared with the moon."}),
monday:(f,q)=>({T:["MONDAY","FUEL"],top:"The first song of your Monday",bot:`${nf(q.n)} Mondays began with ${q.t}.`,why:"The first song of each Monday."}),
five:(f,q)=>({T:["FRIDAY","5 PM"],top:"The moment your weekend starts",bot:`${nf(q.n)} Fridays began with ${q.t} at five.`,why:"The song that follows five o'clock on Fridays."}),
pancake:(f,q)=>({T:["SUNDAY","STACK"],top:"Sundays start late and soft",bot:`First play at ${q.h}, on average.`,why:"The first play on Sundays."}),
duck:(f,q)=>({T:["SHOWER","HITS"],top:"Music between seven and eight",bot:`${nf(q.n)} mornings with music at seven. Often ${q.t}.`,why:"What you play between seven and eight in the morning."}),
pot:(f,q)=>({T:["KITCHEN","DISCO"],top:"Music between six and seven",bot:`${nf(q.n)} evenings with music at six.`,why:"Evenings with music between six and seven."}),
midnight:(f,q)=>({T:["MIDNIGHT"],top:"Right on the stroke of",bot:q.s?`${q.s} seconds before midnight, ${q.t} began.`:`At midnight, ${q.t} began.`,why:"The play that began closest to midnight."}),
lunchb:(f,q)=>({T:["12:30 SHARP"],top:"You are a creature of habit",bot:`${nf(q.p)}% of ${nf(q.n)} lunches began with ${q.a}.`,why:"The half hour after 12:30."}),
hiber:(f,q)=>({T:["YOU","HIBERNATED"],top:`${nf(q.n)} days of total silence`,bot:`${nf(q.n)} days from ${q.d}. ${q.t} came back.`,why:"The longest gap with no plays."}),
leap:(f,q)=>({T:["THE HOUR","THAT NEVER"],top:"When the clocks went forward",bot:`${pl(q.m,"minute")} into ${q.t} when the clocks jumped.`,why:"A play across the clock change."}),
/* what your thumb did */
skip14:(f,q)=>({T:[`${q.s} SECONDS`],top:"About the time a song gets to impress you",bot:`${q.s} seconds: the median before you skip. ${nf(q.n)} songs.`,why:"How long you give a song before you skip it."}),
almost:(f,q)=>({T:["ONE BITE","LEFT"],top:"Songs you quit just before the end",bot:`${nf(q.n)} songs quit in their last seconds.`,why:"Songs skipped in their last seconds."}),
eleven:(f,q)=>({T:[`${nf(q.n)} TIMES`,"IN A ROW"],top:`${q.t}, without a break`,bot:`${nf(q.n)} plays of ${q.t} in a row, on ${q.d}.`,why:"The longest run of one song on repeat."}),
gavein:(f,q)=>({T:["FINE,","IT'S GOOD"],top:`You skipped ${q.t} ${q.s} times`,bot:`${q.t} skipped ${q.s} times, then played ${nf(q.n)} more.`,why:"A song skipped again and again, then loved."}),
comfort:(f,q)=>({T:["IN CASE OF","EMERGENCY"],top:"When nothing feels right",bot:`${nf(q.n)} times ${q.t} rescued a run of four skips.`,why:"What you play after a run of skips."}),
half:(f,q)=>({T:["GOLDFISH","MODE"],top:`${nf(q.n)} songs you started and forgot`,bot:`${nf(q.n)} songs started and left halfway.`,why:"Songs left part way with no skip."}),
undo:(f,q)=>({T:["NO WAIT,","GO BACK"],top:`${nf(q.n)} times you skipped a song`,bot:`${nf(q.n)} skips straight back to the same song.`,why:"Skips taken straight back."}),
/* your love life, in music */
second:(f,q)=>({T:["ROBBED"],top:`${q.t} lost first place by`,bot:`${q.t} lost first place by ${pl(q.n,"play")}.`,why:"The gap between first and second."}),
fling:(f,q)=>({T:["ONE-DAY","STAND"],top:`${q.a}, ${q.d}`,bot:`${nf(q.n)} plays of ${q.a} in one day, never again.`,why:"An artist played all day, then never again."}),
triangle:(f,q)=>({T:["IT'S","COMPLICATED"],top:"A love triangle",bot:`3 artists: ${q.a} in the week, ${q.b} at weekends, ${q.c} after eleven.`,why:"Three artists, three parts of the week."}),
penguin:(f,q)=>({T:["MATED","FOR LIFE"],top:`${q.a} and you`,bot:`${nf(q.n)} weeks, every one with ${q.a}.`,why:"An artist heard every single week."}),
crowd:(f,q)=>({T:["FULL HOUSE"],top:"Guests on your songs",bot:`${nf(q.n)} featured artists; ${q.a} appeared ${nf(q.k)} times.`,why:"Second and third names on your songs."}),
dolls:(f,q)=>({T:["SAME SONG",`${nf(q.n)} VERSIONS`],top:q.t,bot:`${nf(q.n)} versions of ${q.t}.${q.k.length?` ${q.k.join(", ")}.`:""}`,why:"One song in many versions."}),
twin:(f,q)=>({T:["HANG ON"],top:"We are fairly sure you think",bot:`${nf(q.n)} swaps between ${q.a} and ${q.b}.`,why:"Two artists always played back to back."}),
exes:(f,q)=>({T:["THE ONES","YOU LEFT"],top:`${nf(q.n)} songs you once loved`,bot:`${nf(q.n)} old favourites left behind. ${q.t} misses you.`,why:"Old favourites not played this year."}),
jealous:(f,q)=>({T:["CHEATER"],top:`During ${q.a} week`,bot:`${nf(q.n)} plays of ${q.b} in ${q.a}'s biggest week.`,why:"Other artists inside your number one's biggest week."}),
/* records nobody else holds */
cake:(f,q)=>({T:[`SONG ${nf(q.n)}`],top:"Nobody threw you a party, so",bot:`${nf(q.n)} plays. ${q.t} was the one, on ${q.d}.`,why:"The play that made a round number."}),
longest:(f,q)=>({T:[`${nf(q.m)} MINUTES`],top:"The longest song you sat through",bot:`${nf(q.m)} minutes: ${q.t}, all of it${q.n>1?`, ${nf(q.n)} times`:""}.`,why:"The longest song finished."}),
first:(f,q)=>({T:[q.h],top:f.short?"Your very first song on Riff":"The first song of your year",bot:`${q.h}, ${q.d}: ${q.t} was first.`,why:"The first play of them all."}),
middle:(f,q)=>({T:["THE EXACT","MIDDLE"],top:"Half of it came before, half after",bot:`${q.t}, ${q.d}: the exact middle play.`,why:"The middle play of them all."}),
jump:(f,q)=>({T:["BIGGEST","LEAP"],top:"Two songs that should never touch",bot:`${q.n} genres apart: ${q.a} into ${q.b}, on ${q.d}.`,why:"A jump between two genres far apart."}),
flip1:(f,q)=>({T:["COIN FLIP"],top:`${q.a} or ${q.b}`,bot:`${nf(q.n)} plays each for ${q.a} and ${q.b}.`,why:"Two songs tied to the play."}),
/* genres and seasons behaving oddly */
xmas:(f,q)=>({T:["TOO SOON"],top:"Your first Christmas song",bot:`${q.h} on ${q.d}: the first Christmas song.`,why:"The first Christmas title of the year."}),
spook:(f,q)=>({T:["BOO"],top:`${nf(q.n)} titles with a ghost in`,bot:`${nf(q.n)} spooky titles; ${nf(q.oct)} plays in October.`,why:"Halloween titles outside October."}),
only1:(f,q)=>({T:["UNIDENTIFIED"],top:"One play. One genre. No explanation.",bot:`${q.g}, ${q.d} at ${q.h}. One play.`,why:"A genre you played exactly once."}),
month1:(f,q)=>({T:["A PHASE"],top:`For ${nf(q.n)} days you were completely into`,bot:`${nf(q.n)} days of ${q.g}, then nothing.`,why:"A genre confined to a few weeks."}),
dust:(f,q)=>({T:["CRATE","DIGGER"],top:`${nf(q.n)} songs, one play each`,bot:`${nf(q.n)} songs played once.`,why:"Songs with a single play each."}),
trend:(f,q)=>({T:["YOU HEARD","IT FIRST"],top:`${q.t}`,bot:`${q.t} first heard ${q.d}; ${nf(q.n)} days later, ${nf(q.p)} plays in a day.`,why:"How soon after first hearing a song became a habit."}),
/* life at home */
nap:(f,q)=>({T:["ASLEEP BY","TRACK 3"],top:`${nf(q.n)} nights you pressed play`,bot:`${nf(q.n)} nights left playing past eleven.`,why:"Late plays that ran on to the end."}),
chores:(f,q)=>({T:["ROCK AND","LAUNDRY"],top:`Sundays around ${q.h}, half an hour or more`,bot:`${nf(q.n)} Sundays around ${q.h} with music.`,why:"The same slot each Sunday."}),
guilty:(f,q)=>({T:["YOUR","SECRET"],top:"One song you only play after eleven",bot:`${nf(q.n)} plays of ${q.t}, all after dark.`,why:"A song played only late at night."}),
sunday:(f,q)=>({T:["THE BATH","TAPES"],top:"Long evenings and never a skip",bot:`${nf(q.n)} long evenings with no skips.`,why:"Evenings with no skips at all."}),
plants:(f,q)=>({T:["YOU LEFT","IT ON"],top:`${q.h} hours of music with no touch at all`,bot:`${nf(q.h)} hours of music without a touch.`,why:"Long plays with no touch at all."}),
/* under water */
puffer:(f,q)=>({T:["VERY TOUCHY"],top:`${pl(q.n,"song")} with "don't" in the title`,bot:`${nf(q.n)} titles with "don't". "${q.t}", for one.`,why:"Don't, won't and can't in titles."}),
sub:(f,q)=>({T:["GOING DEEP"],top:"How far you go when nobody stops you",bot:`${nf(q.n)} songs by ${q.a} in one sitting.`,why:"The deepest single-artist session."}),
anchor:(f,q)=>({T:["HOLDING","YOU DOWN"],top:"The one thing that never moved",bot:`${nf(q.n)} weeks in your weekly ten: ${q.t}.`,why:"The steadiest song of the year."}),
wreck:(f,q)=>({T:["TREASURE"],top:`Not heard for ${nf(q.m)} months`,bot:`${q.t} back after ${nf(q.m)} months, ${nf(q.n)} plays that week.`,why:"The oldest song to return."}),
lobster:(f,q)=>({T:["IT'S YOUR","LOBSTER"],top:`${q.a}`,bot:`${nf(q.n)} others won a week; ${q.a} always came back.`,why:"The artist you always return to."}),
/* who you are: only the line under the name */
cham:(f,q)=>`${nf(q.n)} genres. You match whoever is in the room.`,
spy:(f,q)=>`${nf(q.p)}% of your listening is between midnight and dawn.`,
wiz:(f,q)=>`${nf(q.n)} songs in a row without one skip.`,
vamp:(f,q)=>`Only ${nf(q.p)}% between five in the morning and noon.`,
urchin:(f,q)=>`${nf(q.n)} songs given less than half a minute.`,
manta:(f,q)=>`${nf(q.n)} evenings without a single skip.`
};
/* What a scene needs beyond plain plays. "genres": Find genres is on and has answers. "year": most of a year of listening, or its claim is false.
   "tempo": beats a minute, which Riff does not keep. "never": cannot be known from what Riff keeps. */
const NEEDS={
"worlds":"genres","octo":"genres","cham":"genres","mayor":"genres","hermit":"genres","only1":"genres","month1":"genres","jump":"genres","butter":"genres","vase":"genres",
"race":"year","cal":"year","exes":"year","penguin":"plays",
"siesta":"tempo","walk":"tempo","sadmath":"tempo","eel":"tempo",
"fast":"never","monthly":"never","summer":"never","shuffle":"never","lonely":"never","commute":"never","repeatq":"never","detec":"never","astro":"never","magpie":"never","snobx":"never","hoard":"never","cook":"never","pirate":"never","crab":"never","whale":"never","sponge":"never","lantern":"never","shark":"never","horse":"never"
};
