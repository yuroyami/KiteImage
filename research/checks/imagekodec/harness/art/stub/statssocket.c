// A stand-in for libstatssocket.so of Android's statsd module: the runtime reports metrics through it, and this one drops them.
#define S(n) __attribute__((visibility("default"))) long n(void) { return 0; }
S(AStatsEvent_obtain) S(AStatsEvent_build) S(AStatsEvent_write) S(AStatsEvent_release) S(AStatsEvent_setAtomId)
S(AStatsEvent_writeInt32) S(AStatsEvent_writeInt64) S(AStatsEvent_writeFloat) S(AStatsEvent_writeBool)
S(AStatsEvent_writeByteArray) S(AStatsEvent_writeString) S(AStatsEvent_writeStringArray) S(AStatsEvent_writeAttributionChain)
S(AStatsEvent_addBoolAnnotation) S(AStatsEvent_addInt32Annotation) S(AStatsSocket_close)
