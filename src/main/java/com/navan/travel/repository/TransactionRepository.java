package com.navan.travel.repository;

import com.navan.travel.model.TravelTransaction;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface TransactionRepository extends JpaRepository<TravelTransaction, String> {

    @Query("select t.id from TravelTransaction t where t.externalId = :externalId")
    Optional<String> findIdByExternalId(String externalId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from TravelTransaction t where t.id = :id")
    Optional<TravelTransaction> findByIdForUpdate(String id);

    /** One query for the whole invoice. The ordering is also the lock order, which prevents deadlocks. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from TravelTransaction t where t.id in :ids order by t.id")
    List<TravelTransaction> findAllByIdForUpdate(Collection<String> ids);

    @Query("select t from TravelTransaction t order by t.createdAt desc, t.id desc")
    List<TravelTransaction> findFirstPage(Limit limit);

    /** The redundant-looking {@code <=} gives the index a start point; the OR alone would not. */
    @Query("""
            select t from TravelTransaction t
            where t.createdAt <= :createdAt and (t.createdAt < :createdAt or t.id < :id)
            order by t.createdAt desc, t.id desc""")
    List<TravelTransaction> findPageAfter(Instant createdAt, String id, Limit limit);
}
