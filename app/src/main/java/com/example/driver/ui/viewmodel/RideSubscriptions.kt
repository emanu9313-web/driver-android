package com.example.driver.ui.viewmodel

import com.example.driver.domain.repository.RideRead
import com.example.driver.domain.repository.RideReadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

@OptIn(ExperimentalCoroutinesApi::class)
internal class RideSubscriptions(private val scope: CoroutineScope) {
    private val attempts = MutableStateFlow(0)
    fun retry() { attempts.update { it + 1 } }

    fun <T> observe(owner: Flow<String?>, query: (String) -> Flow<RideRead<T>>): StateFlow<RideRead<T>> =
        owner.distinctUntilChanged().flatMapLatest { uid ->
            if (uid == null) flowOf(RideRead<T>()) else attempts.flatMapLatest {
                query(uid).onStart { emit(RideRead<T>()) }
            }.runningFold(RideRead<T>()) { previous, next ->
                when (next.status) {
                    RideReadStatus.LOADING, RideReadStatus.ERROR -> next.copy(data = previous.data)
                    RideReadStatus.CACHE -> next.copy(data = previous.data ?: next.data)
                    RideReadStatus.SERVER -> next
                }
            }
        }.stateIn(scope, SharingStarted.Eagerly, RideRead())
}
