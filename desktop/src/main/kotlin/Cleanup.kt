package miumiu

/** Run every release in dependency order. Keep the first failure and attach the rest. */
internal fun cleanup(vararg releases:()->Unit) {
    var failure:Throwable?=null
    for(release in releases) try {
        release()
    } catch(t:Throwable) {
        if(failure==null) failure=t else if(failure!==t) failure.addSuppressed(t)
    }
    failure?.let { throw it }
}
