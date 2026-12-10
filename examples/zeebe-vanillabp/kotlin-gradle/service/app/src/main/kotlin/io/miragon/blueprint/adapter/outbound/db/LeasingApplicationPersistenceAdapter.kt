package io.miragon.blueprint.adapter.outbound.db

import io.miragon.blueprint.adapter.process.LeasingApplicationAggregate
import io.miragon.blueprint.adapter.process.LeasingApplicationJpaRepository
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository
import io.miragon.blueprint.domain.leasing.ApplicationId
import io.miragon.blueprint.domain.leasing.LeasingApplication
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Component

@Component
class LeasingApplicationPersistenceAdapter(
    private val repository: LeasingApplicationJpaRepository,
) : LeasingApplicationRepository {

    override fun save(application: LeasingApplication): LeasingApplication {
        val aggregate = repository.findById(application.id.value.toString())
            .map { existing -> existing.also { it.adopt(application) } }
            .orElseGet { LeasingApplicationAggregate.of(application) }
        return repository.save(aggregate).toDomain()
    }

    override fun findById(id: ApplicationId): LeasingApplication? =
        repository.findById(id.value.toString()).map { it.toDomain() }.orElse(null)

    override fun findAll(criteria: LeasingApplicationRepository.Criteria): LeasingApplicationRepository.Page {
        val pageable = PageRequest.of(criteria.page, criteria.size, Sort.by(Sort.Direction.DESC, "createdAt"))
        val result =
            if (criteria.status != null) {
                repository.findAllByStatus(criteria.status, pageable)
            } else {
                repository.findAll(pageable)
            }
        return LeasingApplicationRepository.Page(
            items = result.content.map { it.toDomain() },
            page = result.number,
            size = result.size,
            totalElements = result.totalElements,
            totalPages = result.totalPages,
        )
    }
}
