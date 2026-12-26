// A stand-in for Android's heapprofd_client_api.so (heap profiling), which needs libraries that a bare runtime does not have.
#define S(n) __attribute__((visibility("default"))) long n(void) { return 0; }
S(AHeapInfo_create) S(AHeapInfo_setEnabledCallback) S(AHeapInfo_setDisabledCallback) S(AHeapInfo_setSourceCallback)
S(AHeapProfile_registerHeap) S(AHeapProfile_reportAllocation) S(AHeapProfile_reportSample) S(AHeapProfile_reportFree)
S(AHeapProfile_initSession) S(AHeapProfileEnableCallbackInfo_getSamplingInterval) S(heapprofd_init_session)
