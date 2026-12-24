package com.tomas.vetclinic.employee;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {

	Optional<Employee> findByUsername(String username);

	boolean existsByUsername(String username);

	boolean existsByUsernameAndIdNot(String username, Long id);

	long countByRoleAndActiveTrue(Role role);

	@Query("""
			select e from Employee e
			where (:role is null or e.role = :role)
			  and (:active is null or e.active = :active)
			""")
	Page<Employee> search(@Param("role") Role role, @Param("active") Boolean active, Pageable pageable);
}
