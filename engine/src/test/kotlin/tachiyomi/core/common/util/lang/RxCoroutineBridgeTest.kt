package tachiyomi.core.common.util.lang

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test
import rx.Observable
import rx.Producer
import rx.subscriptions.Subscriptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class RxCoroutineBridgeTest {

	@Test
	fun awaitSingle_unsubscribesWhenCancelledDuringSynchronousSubscribe() = runBlocking {
		val unsubscribed = AtomicBoolean(false)
		val enteredProducer = CountDownLatch(1)
		val releaseProducer = CountDownLatch(1)

		val observable = Observable.unsafeCreate<String> { subscriber ->
			subscriber.add(
				Subscriptions.create {
					unsubscribed.set(true)
					releaseProducer.countDown()
				},
			)
			subscriber.setProducer(
				Producer { n ->
					if (n > 0L) {
						enteredProducer.countDown()
						// Simulate a legacy extension executing a blocking HTTP call synchronously
						// inside subscribe -> request(1).
						releaseProducer.await(5, TimeUnit.SECONDS)
						if (!subscriber.isUnsubscribed) {
							subscriber.onNext("late-result")
							subscriber.onCompleted()
						}
					}
				},
			)
		}

		// Dispatch subscribe() on Dispatchers.IO so withTimeout's timer thread stays free to
		// trigger cancellation while request(1) is blocked synchronously.
		val timedOut = try {
			withTimeout(150L) {
				withContext(Dispatchers.IO) {
					observable.awaitSingle()
				}
			}
			false
		} catch (_: TimeoutCancellationException) {
			true
		}

		assertTrue("Producer should have been entered", enteredProducer.await(2, TimeUnit.SECONDS))
		assertTrue("Expected TimeoutCancellationException", timedOut)
		assertTrue("Expected subscriber to be unsubscribed on timeout", unsubscribed.get())
	}
}
