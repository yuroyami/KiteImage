// A stand-in for Android's libartpalette-system.so (thread priorities, tracing, ashmem): everything answers "not supported" or "off".
typedef int S;
#define N(n) __attribute__((visibility("default"))) S n(void) { return 3; }
#define OFF(n) __attribute__((visibility("default"))) S n(_Bool* on) { *on = 0; return 0; }
__attribute__((visibility("default"))) S PaletteSchedGetPriority(int tid, int* p) { *p = 5; return 0; }
__attribute__((visibility("default"))) S PaletteSchedSetPriority(int tid, int p) { return 0; }
N(PaletteWriteCrashThreadStacks) N(PaletteTraceBegin) N(PaletteTraceEnd) N(PaletteTraceIntegerValue)
N(PaletteAshmemCreateRegion) N(PaletteAshmemSetProtRegion) N(PaletteCreateOdrefreshStagingDirectory)
OFF(PaletteTraceEnabled) OFF(PaletteShouldReportDex2oatCompilation) OFF(PaletteShouldReportJniInvocations)
N(PaletteNotifyStartDex2oatCompilation) N(PaletteNotifyEndDex2oatCompilation) N(PaletteNotifyDexFileLoaded) N(PaletteNotifyOatFileLoaded)
N(PaletteNotifyBeginJniInvocation) N(PaletteNotifyEndJniInvocation) N(PaletteReportLockContention)
