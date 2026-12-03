/* What each odd scene says. q is that scene's own fact block from Riff (ToyboxQuirks.kt); a scene without its block is never picked.
   Nothing here may claim more than the block says. */
const pl=(n,one,many)=>`${nf(n)} ${n==1?one:many||one+"s"}`,all=w=>w.map(x=>pl(x[0],x[1],x[2])),join=a=>a.length<2?a[0]||"":a.slice(0,-1).join(", ")+" and "+a[a.length-1],list=w=>join(w.map(x=>pl(x[0],x[1],x[2]))),times=n=>n==1?"once":n==2?"twice":`${nf(n)} times`;
const COPY={
/* words in titles */
zoo:(f,q)=>({T:["YOUR ZOO"],top:`${pl(q.n,"song")} with an animal in the title`,bot:`${list(q.w)}. Tap it.`,why:"Animals counted in song titles."}),
storm:(f,q)=>({T:["BAD","WEATHER"],top:`There is weather in ${nf(q.n)} of your titles`,bot:`${list(q.w)}. Tap for thunder.`,why:"Weather words in titles."}),
lunch:(f,q)=>({T:["A FULL","MEAL"],top:"You never listen on an empty stomach",bot:`${list(q.w)}, all in your titles. Squash it.`,why:"Food in song titles."}),
names:(f,q)=>({T:["SO MANY",q.many.toUpperCase()],top:`Your titles call ${nf(q.n)} different people by name`,bot:`${q.c} of the songs call for ${q.one}. Tap the tag.`,why:"First names in titles."}),
shout:(f,q)=>({T:["WHY ARE","WE YELLING"],top:`${nf(q.n)} songs in capital letters`,bot:"Even the sad ones. Tap it and shout back.",why:"Titles written all in capitals."}),
ask:(f,q)=>({T:[`${nf(q.n)}`,"QUESTIONS"],top:"Your titles asked",bot:`"${q.t}", for one. Nobody has answered. Spin it.`,why:"Titles ending in a question mark."}),
love:(f,q)=>({T:[`LOVE ${q.love}`,`HATE ${q.hate}`],top:"Final score, words in your titles",bot:"A comfortable win. Press the heart.",why:"Love counted against hate in titles."}),
sums:(f,q)=>({T:["IT ADDS UP",`TO ${nf(q.sum)}`],top:"Every number in your titles, summed",bot:`${nf(q.n)} numbers, and the biggest is ${q.max}. Flick the beads.`,why:"Numbers in titles, added together."}),
bones:(f,q)=>({T:["SOME","BODY"],top:"Your titles contain enough parts to build",bot:`${list(q.w)}, and no elbows at all. Tap to rattle it.`,why:"Body parts in titles."}),
garage:(f,q)=>({T:["START THE","ENGINE"],top:`${pl(q.n,"title")} with a vehicle in`,bot:`${list(q.w)}. Tap to drive.`,why:"Vehicles in titles."}),
longt:(f,q)=>({T:[`${nf(q.n)} WORDS`],top:"Your longest title",bot:`"${q.t}". Stretch it.`,why:"The longest song title you played."}),
shortt:(f,q)=>({T:q.n==1?["ONE","LETTER"]:[`${nf(q.n)}`,"LETTERS"],top:"Your shortest title",bot:`"${q.t}", by ${q.by}. ${pl(q.p,"play")}. The ant approves.`,why:"The shortest song title you played."}),
az:(f,q)=>({T:q.n==26?["A TO Z"]:q.n==25?["ALL BUT",q.miss[0]]:[`${nf(q.n)} OF 26`],top:"Letters your artists begin with",bot:(q.n==26?"Every single one.":`Nobody yet under ${q.miss.slice(0,4).join(", ")}.`)+" Tap the blocks.",why:"First letters of artist names."}),
atlas:(f,q)=>({T:[`${nf(q.n)} PLACES`],top:"Your titles went to",bot:`${join(q.w.map(x=>`${x[1]} ${times(x[0])}`))}. Spin the globe.`,why:"Place names in titles."}),
royal:(f,q)=>({T:["HIGHLY","STRUNG"],top:"Royalty in your titles",bot:`${list(q.w)}. Tap the crown.`,why:"Kings, queens and the rest in titles."}),
night:(f,q)=>({T:[`MOON ${q.moon}`,`SUN ${q.sun}`],top:"Final score, in your titles",bot:"Nights, moons and stars against days, mornings and suns. Tap the moon.",why:"Moon and night against sun and day in titles."}),
broke:(f,q)=>({T:["MONEY","TALKS"],top:`${pl(q.n,"title")} with money in`,bot:`${list(q.w)}. Shake the pig.`,why:"Money words in titles."}),
paren:(f,q)=>({T:["BRACKETS"],top:"Songs with something to add",bot:`${nf(q.n)} titles came with brackets.${q.two?` ${q.two} had two sets.`:""} Tap to close them.`,why:"Brackets in titles."}),
/* what the clock saw */
toast:(f,q)=>({T:["3:00 AM","AND AWAKE"],top:"Between three and half past",bot:`you pressed play ${nf(q.n)} times. Once, it was ${q.t}. Tap for toast.`,why:"Plays between three and half past in the morning."}),
wish:(f,q)=>({T:["11:11"],top:"Make a wish",bot:`A song of yours began at 11:11 on ${nf(q.n)} days. Spin the clover.`,why:"Plays at 11:11, to the minute."}),
f13:(f,q)=>({T:["FRIDAY","THE 13TH"],top:"What you played on",bot:`${q.t}, ${nf(q.n)} times, and nothing bad happened. Pet the cat.`,why:"The most played song on every Friday the 13th."}),
moonp:(f,q)=>({T:["AROOO"],top:"What a full moon does to you",bot:`You play ${nf(q.p)}% more. We checked all ${nf(q.n)} of them. Tap to howl.`,why:"Daily minutes compared with the moon."}),
monday:(f,q)=>({T:["MONDAY","FUEL"],top:"The first song of your Monday",bot:`${q.t}, on ${nf(q.n)} Mondays out of ${q.of}. Tap to stir.`,why:"The first song of each Monday."}),
five:(f,q)=>({T:["FRIDAY","5 PM"],top:"The moment your weekend starts",bot:`${q.t}, on ${nf(q.n)} Fridays. Tap for lift-off.`,why:"The song that follows five o'clock on Fridays."}),
pancake:(f,q)=>({T:["SUNDAY","STACK"],top:"Sundays start late and soft",bot:`First song at ${q.h} on average. Flip one.`,why:"The first play on Sundays."}),
duck:(f,q)=>({T:["SHOWER","HITS"],top:"Music between seven and eight",bot:`${nf(q.n)} mornings. The encore is often ${q.t}. Squeeze the duck.`,why:"What you play between seven and eight in the morning."}),
pot:(f,q)=>({T:["KITCHEN","DISCO"],top:"Music between six and seven",bot:`${nf(q.n)} evenings. Nothing burned, we hope. Lift the lid.`,why:"Evenings with music between six and seven."}),
midnight:(f,q)=>({T:["MIDNIGHT"],top:"Right on the stroke of",bot:`On ${q.d}, ${q.t} began ${q.s?pl(q.s,"second")+" away from":"at exactly"} twelve. Tap the clock.`,why:"The play that began closest to midnight."}),
lunchb:(f,q)=>({T:["12:30 SHARP"],top:"You are a creature of habit",bot:`${nf(q.n)} lunches, and ${nf(q.p)}% of them began with ${q.a}. Take a bite.`,why:"The half hour after 12:30."}),
hiber:(f,q)=>({T:["YOU","HIBERNATED"],top:`${nf(q.n)} days of total silence`,bot:`From ${q.d}. You came back with ${q.t}. Wake the bear.`,why:"The longest gap with no plays."}),
leap:(f,q)=>({T:["THE HOUR","THAT NEVER"],top:"When the clocks went forward",bot:`you were ${pl(q.m,"minute")} into ${q.t}, and an hour went missing. Tap the cuckoo.`,why:"A play across the clock change."}),
/* what your thumb did */
skip14:(f,q)=>({T:[`${q.s} SECONDS`],top:"About the time a song gets to impress you",bot:`${nf(q.n)} songs did not make it past the first minute. Tap the bouncer.`,why:"How long you give a song before you skip it."}),
almost:(f,q)=>({T:["ONE BITE","LEFT"],top:"Songs you quit just before the end",bot:`${nf(q.n)} of them. You know how they end. Tap to finish it.`,why:"Songs skipped in their last seconds."}),
eleven:(f,q)=>({T:[`${nf(q.n)} TIMES`,"IN A ROW"],top:`${q.t}, without a break`,bot:`On ${q.d}. We are not judging. The parrot is. Tap the parrot.`,why:"The longest run of one song on repeat."}),
gavein:(f,q)=>({T:["FINE,","IT'S GOOD"],top:`You skipped ${q.t} ${q.s} times`,bot:`Then you let it finish. And played it ${nf(q.n)} more times. Peel the onion.`,why:"A song skipped again and again, then loved."}),
comfort:(f,q)=>({T:["IN CASE OF","EMERGENCY"],top:"When nothing feels right",bot:`After four skips in a row you stay with ${q.t}. It has worked ${nf(q.n)} times. Hug the bear.`,why:"What you play after a run of skips."}),
half:(f,q)=>({T:["GOLDFISH","MODE"],top:`${nf(q.n)} songs you started and forgot`,bot:"Press play, walk off, come back, press play on something else. Tap the bowl.",why:"Songs left part way with no skip."}),
undo:(f,q)=>({T:["NO WAIT,","GO BACK"],top:`${nf(q.n)} times you skipped a song`,bot:"and went straight back to it. Throw the yo-yo.",why:"Skips taken straight back."}),
/* your love life, in music */
second:(f,q)=>({T:["ROBBED"],top:`${q.t} lost first place by`,bot:`${pl(q.n,"play")}. It has been told. Tap the banana skin.`,why:"The gap between first and second."}),
fling:(f,q)=>({T:["ONE-DAY","STAND"],top:`${q.a}, ${q.d}`,bot:`${nf(q.n)} plays in one day. Never again. Tap the match.`,why:"An artist played all day, then never again."}),
triangle:(f,q)=>({T:["IT'S","COMPLICATED"],top:"A love triangle",bot:`${q.a} in the week, ${q.b} at weekends, ${q.c} after eleven at night. Strike it.`,why:"Three artists, three parts of the week."}),
penguin:(f,q)=>({T:["MATED","FOR LIFE"],top:`${q.a} and you`,bot:`No week without them since ${q.d}. Penguins respect this. Tap it.`,why:"An artist heard every single week."}),
crowd:(f,q)=>({T:["FULL HOUSE"],top:"Guests on your songs",bot:`${nf(q.n)} featured artists. ${q.a} turned up ${nf(q.k)} times. Knock.`,why:"Second and third names on your songs."}),
dolls:(f,q)=>({T:["SAME SONG",`${nf(q.n)} VERSIONS`],top:q.t,bot:`${q.k.length?`The original, ${q.k.join(", ")}.`:"You kept them all busy."} Open her.`,why:"One song in many versions."}),
twin:(f,q)=>({T:["HANG ON"],top:"We are fairly sure you think",bot:`${q.a} and ${q.b} are the same person. You swap between them ${nf(q.n)} times. Pull the socks.`,why:"Two artists always played back to back."}),
exes:(f,q)=>({T:["THE ONES","YOU LEFT"],top:`${nf(q.n)} songs you once loved`,bot:`Played ten times or more, then not once this year. ${q.t} misses you. Water it.`,why:"Old favourites not played this year."}),
jealous:(f,q)=>({T:["CHEATER"],top:`During ${q.a} week`,bot:`you slipped in ${q.b} ${nf(q.n)} times. They know. Tap the cactus.`,why:"Other artists inside your number one's biggest week."}),
/* records nobody else holds */
cake:(f,q)=>({T:[`SONG ${nf(q.n)}`],top:"Nobody threw you a party, so",bot:`It was ${q.t}, on ${q.d}. Blow out the candles.`,why:"The play that made a round number."}),
longest:(f,q)=>({T:[`${nf(q.m)} MINUTES`],top:"The longest song you sat through",bot:`${q.t}, all of it${q.n>1?`, ${nf(q.n)} times`:""}. Race the tortoise.`,why:"The longest song finished."}),
first:(f,q)=>({T:[q.h],top:f.short?"Your very first song on Riff":"The first song of your year",bot:`${q.t}, ${q.d}. Light it.`,why:"The first play of them all."}),
middle:(f,q)=>({T:["THE EXACT","MIDDLE"],top:"Half of it came before, half after",bot:`${q.t}, ${q.d}. A song with no idea of its importance. Tip it.`,why:"The middle play of them all."}),
jump:(f,q)=>({T:["BIGGEST","LEAP"],top:"Two songs that should never touch",bot:`${q.a} straight into ${q.b}, on ${q.d}. Bounce the kangaroo.`,why:"A jump between two genres far apart."}),
flip1:(f,q)=>({T:["COIN FLIP"],top:`${q.a} or ${q.b}`,bot:`Exactly ${nf(q.n)} plays each. It had to be settled somehow. Flip it.`,why:"Two songs tied to the play."}),
/* genres and seasons behaving oddly */
xmas:(f,q)=>({T:["TOO SOON"],top:"Your first Christmas song",bot:`${q.d}, at ${q.h}. The snowman has not even been built. Tap him.`,why:"The first Christmas title of the year."}),
spook:(f,q)=>({T:["BOO"],top:`${nf(q.n)} titles with a ghost in`,bot:`${q.oct?`Only ${q.oct} of the plays were in October`:"Not one play was in October"}. You do you. Light the pumpkin.`,why:"Halloween titles outside October."}),
only1:(f,q)=>({T:["UNIDENTIFIED"],top:"One play. One genre. No explanation.",bot:`${q.g}, ${q.d}, ${q.h}. Wave at it.`,why:"A genre you played exactly once."}),
month1:(f,q)=>({T:["A PHASE"],top:`For ${nf(q.n)} days you were completely into`,bot:`${q.g}. Before and after, nothing. Admire the moustache.`,why:"A genre confined to a few weeks."}),
dust:(f,q)=>({T:["CRATE","DIGGER"],top:`${nf(q.n)} songs, one play each`,bot:"They came round once and never again. Dust them off, tap the broom.",why:"Songs with a single play each."}),
trend:(f,q)=>({T:["YOU HEARD","IT FIRST"],top:`${q.t}`,bot:`First heard on ${q.d}. ${pl(q.n,"day")} later you played it ${nf(q.p)} times in a day. Claim the trophy.`,why:"How soon after first hearing a song became a habit."}),
/* life at home */
nap:(f,q)=>({T:["ASLEEP BY","TRACK 3"],top:`${nf(q.n)} nights you pressed play`,bot:"and let it run on past eleven without a touch. We think you were gone. Count the sheep.",why:"Late plays that ran on to the end."}),
chores:(f,q)=>({T:["ROCK AND","LAUNDRY"],top:`Sundays around ${q.h}, half an hour or more`,bot:`${nf(q.n)} Sundays. Your floors have never been cleaner. Start the spin.`,why:"The same slot each Sunday."}),
guilty:(f,q)=>({T:["YOUR","SECRET"],top:"One song you only play after eleven",bot:`${q.t}. ${nf(q.n)} times, never before dark. We will say nothing. Open the book.`,why:"A song played only late at night."}),
sunday:(f,q)=>({T:["THE BATH","TAPES"],top:"Long evenings and never a skip",bot:`${nf(q.n)} evenings of more than half an hour. Pop the bubbles.`,why:"Evenings with no skips at all."}),
plants:(f,q)=>({T:["YOU LEFT","IT ON"],top:`${q.h} hours of music with no touch at all`,bot:"Two hours and more at a time. Very good for plants. Tap it.",why:"Long plays with no touch at all."}),
/* under water */
puffer:(f,q)=>({T:["VERY TOUCHY"],top:`${pl(q.n,"song")} with "don't" in the title`,bot:`"${q.t}", for one. Poke the puffer.`,why:"Don't, won't and can't in titles."}),
sub:(f,q)=>({T:["GOING DEEP"],top:"How far you go when nobody stops you",bot:`${nf(q.n)} different songs by ${q.a} in a single sitting. Turn the periscope.`,why:"The deepest single-artist session."}),
anchor:(f,q)=>({T:["HOLDING","YOU DOWN"],top:"The one thing that never moved",bot:`${q.t} stayed in your weekly ten for ${nf(q.n)} weeks. Haul it up.`,why:"The steadiest song of the year."}),
wreck:(f,q)=>({T:["TREASURE"],top:`Not heard for ${nf(q.m)} months`,bot:`${q.t} came back up on ${q.d}, and you played it ${nf(q.n)} times that week. Open the chest.`,why:"The oldest song to return."}),
lobster:(f,q)=>({T:["IT'S YOUR","LOBSTER"],top:`${q.a}`,bot:`${nf(q.n)} other artists won a week this year. You always went home to the same one. Shake a claw.`,why:"The artist you always return to."}),
/* who you are: only the line under the name */
cham:(f,q)=>`${nf(q.n)} genres. You match whoever is in the room. Tap to change.`,
spy:(f,q)=>`${nf(q.p)}% of your listening is between midnight and dawn. We saw nothing. Tip the hat.`,
wiz:(f,q)=>`${nf(q.n)} songs in a row without one skip. You cannot explain it. Nor can we. Cast something.`,
vamp:(f,q)=>`Only ${nf(q.p)}% of it between five in the morning and noon. Open the coffin. Carefully.`,
urchin:(f,q)=>`You gave ${nf(q.n)} songs less than half a minute. High standards, sharp edges. Touch it. Gently.`,
manta:(f,q)=>`Whole evenings without a single skip. ${nf(q.n)} of them. Let it glide.`
};
/* What a scene needs beyond plain plays. "genres": Find genres is on and has answers. "year": most of a year of listening, or its claim is false.
   "tempo": beats a minute, which Riff does not keep. "never": cannot be known from what Riff keeps. */
const NEEDS={
"worlds":"genres","octo":"genres","cham":"genres","mayor":"genres","hermit":"genres","only1":"genres","month1":"genres","jump":"genres","butter":"genres","vase":"genres",
"race":"year","cal":"year","exes":"year","penguin":"plays",
"siesta":"tempo","walk":"tempo","sadmath":"tempo","eel":"tempo",
"fast":"never","monthly":"never","summer":"never","shuffle":"never","lonely":"never","commute":"never","repeatq":"never","detec":"never","astro":"never","magpie":"never","snobx":"never","hoard":"never","cook":"never","pirate":"never","crab":"never","whale":"never","sponge":"never","lantern":"never","shark":"never","horse":"never"
};
