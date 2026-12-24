package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import com.tomas.vetclinic.catalog.Medication;
import com.tomas.vetclinic.catalog.MedicationRepository;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.owner.OwnerRepository;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.pet.PetRepository;
import com.tomas.vetclinic.pet.Species;
import com.tomas.vetclinic.security.TestUsers;

import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Test helper that seeds owners, pets and appointments in any status directly through the repositories (the status
 * setter is package-private, which is why this class lives in the appointment package). Every call creates unique data.
 */
@Component
class AppointmentSeeder {

	private final OwnerRepository ownerRepository;

	private final PetRepository petRepository;

	private final AppointmentRepository appointmentRepository;

	private final MedicationRepository medicationRepository;

	private final TestUsers testUsers;

	private final PlatformTransactionManager transactionManager;

	AppointmentSeeder(OwnerRepository ownerRepository, PetRepository petRepository,
			AppointmentRepository appointmentRepository, MedicationRepository medicationRepository,
			TestUsers testUsers, PlatformTransactionManager transactionManager) {
		this.ownerRepository = ownerRepository;
		this.petRepository = petRepository;
		this.appointmentRepository = appointmentRepository;
		this.medicationRepository = medicationRepository;
		this.testUsers = testUsers;
		this.transactionManager = transactionManager;
	}

	Owner owner() {
		String phone = "+" + ThreadLocalRandom.current().nextLong(1_000_000_000_00L, 9_999_999_999_99L);
		return ownerRepository.save(new Owner("Seed Owner " + UUID.randomUUID(), phone, null));
	}

	Pet pet(Owner owner) {
		return petRepository.save(new Pet(owner, "Seed Pet " + UUID.randomUUID(), Species.DOG));
	}

	Appointment appointment(Pet pet, Employee vet, AppointmentStatus status, LocalDateTime dateTime) {
		Appointment appointment = new Appointment(dateTime, pet, vet, testUsers.createAdmin(), "Checkup");
		appointment.setStatus(status);
		return appointmentRepository.save(appointment);
	}

	/** Sets the anamnesis and the diagnosis and adds one prescription of a new medication. */
	Medication withNotesAndPrescription(Long appointmentId, String anamnesis, String diagnosis) {
		String sku = "HIST-" + UUID.randomUUID();
		Medication medication = medicationRepository.save(
				new Medication(sku, "Medication " + sku, "tablet", new BigDecimal("2.00"), new BigDecimal("5.00")));
		new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
			Appointment appointment = appointmentRepository.findById(appointmentId).orElseThrow();
			appointment.setAnamnesis(anamnesis);
			appointment.setDiagnosis(diagnosis);
			appointment.addPrescription(medication, "1 tablet", "once a day", 5);
		});
		return medication;
	}

	void softDeletePet(Long petId) {
		Pet pet = petRepository.findById(petId).orElseThrow();
		pet.markDeleted();
		petRepository.save(pet);
	}

	void softDeleteOwner(Long ownerId) {
		Owner owner = ownerRepository.findById(ownerId).orElseThrow();
		owner.markDeleted();
		ownerRepository.save(owner);
	}
}
