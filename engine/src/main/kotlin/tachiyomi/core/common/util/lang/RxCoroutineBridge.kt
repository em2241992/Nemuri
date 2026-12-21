package tachiyomi.core.common.util.lang

import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resumeWithException
import rx.Observable
import rx.Subscriber

suspend fun <T> Observable<T>.awaitSingle(): T = single().awaitOne()

@OptIn(InternalCoroutinesApi::class)
private suspend fun <T> Observable<T>.awaitOne(): T = suspendCancellableCoroutine { cont ->
	val subscriber = object : Subscriber<T>() {
		override fun onStart() {
			request(1)
		}

		override fun onNext(t: T) {
			val token = cont.tryResume(t)
			if (token != null) {
				cont.completeResume(token)
			}
		}

		override fun onCompleted() {
			if (cont.isActive) {
				cont.resumeWithException(IllegalStateException("Should have invoked onNext"))
			}
		}

		override fun onError(e: Throwable) {
			// Match Mihon's atomic resume: RxJava 1 may race a cancellation with its
			// NoSuchElementException, and a plain isActive check is not race-safe.
			val token = cont.tryResumeWithException(e)
			if (token != null) {
				cont.completeResume(token)
			}
		}
	}
	// Register cancellation BEFORE subscribe(): legacy Mihon extensions execute HTTP calls
	// synchronously inside subscribe -> request(1), so registering after subscribe misses cancellation.
	cont.invokeOnCancellation { subscriber.unsubscribe() }
	subscribe(subscriber)
}
