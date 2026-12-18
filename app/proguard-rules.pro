# Project-specific R8 rules go here.

# Reproducible builds (F-Droid): R8 9.5 decides by thread timing whether the Continuation parameter of emitAbort and
# of its access$emitAbort bridge becomes ContinuationImpl, so two builds of the same commit could differ. Keeping both
# signatures fixes the choice; the methods can still be renamed and removed. Same case and fix:
# https://github.com/stcksmsh/overgrown/pull/63
-keepclassmembers,allowobfuscation,allowshrinking class kotlinx.coroutines.flow.FlowKt__LimitKt {
    *** *emitAbort*(...);
}
