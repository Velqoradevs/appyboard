package app.appy.board

/** What often follows a word, for the moment before anything of the next one is typed. */
object NextWords {
    private val FOLLOW: Map<String, List<String>> = """
        i:am,have,will|you:are,can,have|he:is,was,said|she:is,was,said|we:are,can,will|they:are,were,have|it:is,was,will
        i'm:going,not,so|don't:know,have,want|can't:wait,believe,do|didn't:know,get,see|that's:great,why,what|it's:a,not,okay
        how:are,is,much|what:is,are,do|where:are,is,do|when:are,is,will|why:are,is,not|who:is,are,was|which:one,is,are
        thank:you|thanks:for,a,so|good:morning,night,luck|happy:birthday,new,to|new:year,one,phone|see:you,the,it
        let:me,us,them|lets:go,see,do|let's:go,see,do|please:let,send,call|call:me,you,him|send:me,it,the|give:me,it,us|tell:me,him,them
        are:you,we,they|is:the,it,that|am:not,going,so|was:a,the,not|were:you,not,the|will:be,you,not|would:be,like,you|could:be,you,not
        can:you,i,we|do:you,not,it|did:you,not,it|have:a,you,to|has:been,a,to|had:a,to,been|be:a,there,able|been:a,to,there
        going:to,on,out|want:to,it,a|need:to,a,it|like:to,this,it|love:you,it,this|know:what,how,that|think:it,so,that|hope:you,it,this
        looking:forward,for,at|forward:to|talk:to,about,later|working:on,from,with|waiting:for|sorry:for,i,to|sure:i,you,it
        the:best,same,first|a:lot,few,good|an:hour,email,idea|to:be,the,do|of:the,course,my|in:the,a,my|on:the,my,your|at:the,home,work
        for:the,you,a|with:you,the,my|from:the,my,home|about:the,it,that|by:the,tomorrow,now|as:well,soon,a|soon:as|if:you,i,it|and:i,the,then
        but:i,it,not|so:i,much,that|very:good,much,nice|too:much,late,many|much:better,more,love|more:than,time,about|just:a,want,got
        my:name,phone,friend|your:name,number,time|our:team,website,new|this:is,week,time|that:is,the,you|there:is,are,was|here:is,are,we
        yes:i,it,please|no:problem,i,one|ok:i,then,thanks|okay:i,then,thanks|hi:how,i,there|hello:how,i,there|hey:how,what,are
        last:night,week,time|next:week,time,month|one:of,more,day|first:time,of,one|right:now,away|tomorrow:morning,at,i|today:i,is,at
        kya:hai,hua,kar|kaise:ho,hai,hain|kahan:ho,hai,se|aap:kaise,ka,ko|main:theek,bhi,ghar|mein:hai,bhi,theek|theek:hai,hoon|nahi:hai,yaar,pata
        assalamu:alaikum|walaikum:assalam|jazakallah:khair|in:the,a,my|kar:raha,rahi,do|ho:gaya,raha,gayi|hai:kya,na,aur|bahut:accha,bahut,zyada
    """.trim().split('|', '\n').map { it.trim() }.filter { ':' in it }
        .associate { it.substringBefore(':') to it.substringAfter(':').split(',') }

    fun after(word: String): List<String> = FOLLOW[word] ?: emptyList()
}
