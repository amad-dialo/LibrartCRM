SET FOREIGN_KEY_CHECKS=0;

CREATE TABLE `authors` (
  `id` INTEGER PRIMARY KEY,
  `first_name` VARCHAR(100) NOT NULL,
  `last_name` VARCHAR(100) NOT NULL,
  `biography` TEXT NOT NULL,
  `birth_date` DATE NOT NULL,
  `death_date` DATE
);

CREATE TABLE `books` (
  `id` INTEGER PRIMARY KEY,
  `title` VARCHAR(255) NOT NULL,
  `isbn` VARCHAR(13) UNIQUE NOT NULL,
  `publication_year` INTEGER NOT NULL,
  `publisher_id` INTEGER NOT NULL,
  `category_id` INTEGER NOT NULL,
  `language_id` INTEGER NOT NULL,
  `pages` INTEGER NOT NULL,
  `description` TEXT NOT NULL
);

CREATE TABLE `addresses` (
  `id` INTEGER PRIMARY KEY,
  `street` VARCHAR(255) NOT NULL,
  `city` VARCHAR(100) NOT NULL,
  `state` VARCHAR(100) NOT NULL,
  `postal_code` VARCHAR(20) NOT NULL,
  `country` VARCHAR(100) NOT NULL
);

CREATE TABLE `categories` (
  `id` INTEGER PRIMARY KEY,
  `name` VARCHAR(100) UNIQUE NOT NULL,
  `description` TEXT NOT NULL
);

CREATE TABLE `staff_profiles` (
  `id` INTEGER PRIMARY KEY,
  `user_id` INTEGER UNIQUE NOT NULL,
  `library_id` INTEGER NOT NULL,
  `salary` DECIMAL(10,2) NOT NULL,
  `hire_date` DATE NOT NULL
);

CREATE TABLE `purchase_orders` (
  `id` INTEGER PRIMARY KEY,
  `supplier_id` INTEGER NOT NULL,
  `order_date` TIMESTAMP NOT NULL,
  `delivery_date` TIMESTAMP,
  `total_cost` DECIMAL(10,2) NOT NULL,
  `status` VARCHAR(50) NOT NULL,
  `staff_id` INTEGER NOT NULL
);

CREATE TABLE `loans` (
  `id` INTEGER PRIMARY KEY,
  `copy_id` INTEGER NOT NULL,
  `membership_id` INTEGER NOT NULL,
  `loan_date` TIMESTAMP NOT NULL,
  `due_date` TIMESTAMP NOT NULL,
  `return_date` TIMESTAMP,
  `staff_id` INTEGER NOT NULL
);

CREATE TABLE `languages` (
  `id` INTEGER PRIMARY KEY,
  `code` VARCHAR(10) UNIQUE NOT NULL,
  `name` VARCHAR(100) UNIQUE NOT NULL
);

CREATE TABLE `order_items` (
  `id` INTEGER PRIMARY KEY,
  `purchase_order_id` INTEGER NOT NULL,
  `book_id` INTEGER NOT NULL,
  `quantity` INTEGER NOT NULL,
  `unit_price` DECIMAL(10,2) NOT NULL
);

CREATE TABLE `reservations` (
  `id` INTEGER PRIMARY KEY,
  `book_id` INTEGER NOT NULL,
  `membership_id` INTEGER NOT NULL,
  `reservation_date` TIMESTAMP NOT NULL,
  `expiration_date` TIMESTAMP NOT NULL,
  `status` VARCHAR(50) NOT NULL
);

CREATE TABLE `book_authors` (
  `book_id` INTEGER NOT NULL,
  `author_id` INTEGER NOT NULL
);

CREATE TABLE `memberships` (
  `id` INTEGER PRIMARY KEY,
  `user_id` INTEGER UNIQUE NOT NULL,
  `library_id` INTEGER NOT NULL,
  `card_number` VARCHAR(50) UNIQUE NOT NULL,
  `registration_date` DATE NOT NULL,
  `expiration_date` DATE NOT NULL,
  `status` VARCHAR(50) NOT NULL
);

CREATE TABLE `notifications` (
  `id` INTEGER PRIMARY KEY,
  `user_id` INTEGER NOT NULL,
  `template_id` INTEGER NOT NULL,
  `sent_date` TIMESTAMP NOT NULL,
  `status` VARCHAR(50) NOT NULL
);

CREATE TABLE `events` (
  `id` INTEGER PRIMARY KEY,
  `title` VARCHAR(255) NOT NULL,
  `description` TEXT NOT NULL,
  `start_time` TIMESTAMP NOT NULL,
  `end_time` TIMESTAMP NOT NULL,
  `capacity` INTEGER NOT NULL,
  `library_id` INTEGER NOT NULL
);

CREATE TABLE `notification_templates` (
  `id` INTEGER PRIMARY KEY,
  `name` VARCHAR(100) UNIQUE NOT NULL,
  `subject` VARCHAR(255) NOT NULL,
  `body` TEXT NOT NULL
);

CREATE TABLE `copies` (
  `id` INTEGER PRIMARY KEY,
  `book_id` INTEGER NOT NULL,
  `library_id` INTEGER NOT NULL,
  `barcode` VARCHAR(50) UNIQUE NOT NULL,
  `condition` VARCHAR(50) NOT NULL,
  `status` VARCHAR(50) NOT NULL
);

CREATE TABLE `users` (
  `id` INTEGER PRIMARY KEY,
  `first_name` VARCHAR(100) NOT NULL,
  `last_name` VARCHAR(100) NOT NULL,
  `email` VARCHAR(255) UNIQUE NOT NULL,
  `phone` VARCHAR(50) NOT NULL,
  `password_hash` VARCHAR(255) NOT NULL,
  `role_id` INTEGER NOT NULL,
  `address_id` INTEGER NOT NULL
);

CREATE TABLE `reviews` (
  `id` INTEGER PRIMARY KEY,
  `book_id` INTEGER NOT NULL,
  `user_id` INTEGER NOT NULL,
  `rating` INTEGER NOT NULL,
  `comment` TEXT NOT NULL,
  `review_date` TIMESTAMP NOT NULL
);

CREATE TABLE `payments` (
  `id` INTEGER PRIMARY KEY,
  `fine_id` INTEGER NOT NULL,
  `amount` DECIMAL(10,2) NOT NULL,
  `payment_date` TIMESTAMP NOT NULL,
  `payment_method` VARCHAR(50) NOT NULL,
  `staff_id` INTEGER NOT NULL
);

CREATE TABLE `fines` (
  `id` INTEGER PRIMARY KEY,
  `loan_id` INTEGER NOT NULL,
  `fine_policy_id` INTEGER NOT NULL,
  `amount` DECIMAL(10,2) NOT NULL,
  `paid_amount` DECIMAL(10,2) NOT NULL,
  `status` VARCHAR(50) NOT NULL
);

CREATE TABLE `book_tag_mappings` (
  `book_id` INTEGER NOT NULL,
  `tag_id` INTEGER NOT NULL
);

CREATE TABLE `libraries` (
  `id` INTEGER PRIMARY KEY,
  `name` VARCHAR(255) NOT NULL,
  `address_id` INTEGER NOT NULL,
  `phone` VARCHAR(50) NOT NULL,
  `email` VARCHAR(255) UNIQUE NOT NULL
);

CREATE TABLE `suppliers` (
  `id` INTEGER PRIMARY KEY,
  `name` VARCHAR(255) NOT NULL,
  `address_id` INTEGER NOT NULL,
  `phone` VARCHAR(50) NOT NULL,
  `email` VARCHAR(255) UNIQUE NOT NULL
);

CREATE TABLE `audit_logs` (
  `id` INTEGER PRIMARY KEY,
  `user_id` INTEGER NOT NULL,
  `action` VARCHAR(255) NOT NULL,
  `action_date` TIMESTAMP NOT NULL,
  `ip_address` VARCHAR(45) NOT NULL
);

CREATE TABLE `book_tags` (
  `id` INTEGER PRIMARY KEY,
  `name` VARCHAR(50) UNIQUE NOT NULL
);

CREATE TABLE `event_registrations` (
  `id` INTEGER PRIMARY KEY,
  `event_id` INTEGER NOT NULL,
  `user_id` INTEGER NOT NULL,
  `registration_date` TIMESTAMP NOT NULL
);

CREATE TABLE `library_hours` (
  `id` INTEGER PRIMARY KEY,
  `library_id` INTEGER NOT NULL,
  `day_of_week` INTEGER NOT NULL,
  `open_time` TIME NOT NULL,
  `close_time` TIME NOT NULL
);

CREATE TABLE `roles` (
  `id` INTEGER PRIMARY KEY,
  `name` VARCHAR(50) UNIQUE NOT NULL,
  `description` TEXT NOT NULL
);

CREATE TABLE `fine_policies` (
  `id` INTEGER PRIMARY KEY,
  `name` VARCHAR(100) UNIQUE NOT NULL,
  `daily_rate` DECIMAL(5,2) NOT NULL,
  `max_fine` DECIMAL(5,2) NOT NULL
);

CREATE TABLE `publishers` (
  `id` INTEGER PRIMARY KEY,
  `name` VARCHAR(255) NOT NULL,
  `address_id` INTEGER NOT NULL,
  `phone` VARCHAR(50) NOT NULL,
  `email` VARCHAR(255) UNIQUE NOT NULL,
  `website` VARCHAR(255) NOT NULL
);

ALTER TABLE `loans` ADD FOREIGN KEY (`staff_id`) REFERENCES `staff_profiles` (`id`);

ALTER TABLE `book_tag_mappings` ADD FOREIGN KEY (`tag_id`) REFERENCES `book_tags` (`id`);

ALTER TABLE `books` ADD FOREIGN KEY (`publisher_id`) REFERENCES `publishers` (`id`);

ALTER TABLE `staff_profiles` ADD FOREIGN KEY (`user_id`) REFERENCES `users` (`id`);

ALTER TABLE `libraries` ADD FOREIGN KEY (`address_id`) REFERENCES `addresses` (`id`);

ALTER TABLE `books` ADD FOREIGN KEY (`category_id`) REFERENCES `categories` (`id`);

ALTER TABLE `loans` ADD FOREIGN KEY (`copy_id`) REFERENCES `copies` (`id`);

ALTER TABLE `reviews` ADD FOREIGN KEY (`user_id`) REFERENCES `users` (`id`);

ALTER TABLE `purchase_orders` ADD FOREIGN KEY (`supplier_id`) REFERENCES `suppliers` (`id`);

ALTER TABLE `book_authors` ADD FOREIGN KEY (`book_id`) REFERENCES `books` (`id`);

ALTER TABLE `order_items` ADD FOREIGN KEY (`book_id`) REFERENCES `books` (`id`);

ALTER TABLE `event_registrations` ADD FOREIGN KEY (`event_id`) REFERENCES `events` (`id`);

ALTER TABLE `notifications` ADD FOREIGN KEY (`user_id`) REFERENCES `users` (`id`);

ALTER TABLE `audit_logs` ADD FOREIGN KEY (`user_id`) REFERENCES `users` (`id`);

ALTER TABLE `event_registrations` ADD FOREIGN KEY (`user_id`) REFERENCES `users` (`id`);

ALTER TABLE `library_hours` ADD FOREIGN KEY (`library_id`) REFERENCES `libraries` (`id`);

ALTER TABLE `purchase_orders` ADD FOREIGN KEY (`staff_id`) REFERENCES `staff_profiles` (`id`);

ALTER TABLE `copies` ADD FOREIGN KEY (`library_id`) REFERENCES `libraries` (`id`);

ALTER TABLE `order_items` ADD FOREIGN KEY (`purchase_order_id`) REFERENCES `purchase_orders` (`id`);

ALTER TABLE `memberships` ADD FOREIGN KEY (`user_id`) REFERENCES `users` (`id`);

ALTER TABLE `users` ADD FOREIGN KEY (`role_id`) REFERENCES `roles` (`id`);

ALTER TABLE `payments` ADD FOREIGN KEY (`fine_id`) REFERENCES `fines` (`id`);

ALTER TABLE `users` ADD FOREIGN KEY (`address_id`) REFERENCES `addresses` (`id`);

ALTER TABLE `book_authors` ADD FOREIGN KEY (`author_id`) REFERENCES `authors` (`id`);

ALTER TABLE `notifications` ADD FOREIGN KEY (`template_id`) REFERENCES `notification_templates` (`id`);

ALTER TABLE `loans` ADD FOREIGN KEY (`membership_id`) REFERENCES `memberships` (`id`);

ALTER TABLE `memberships` ADD FOREIGN KEY (`library_id`) REFERENCES `libraries` (`id`);

ALTER TABLE `events` ADD FOREIGN KEY (`library_id`) REFERENCES `libraries` (`id`);

ALTER TABLE `books` ADD FOREIGN KEY (`language_id`) REFERENCES `languages` (`id`);

ALTER TABLE `payments` ADD FOREIGN KEY (`staff_id`) REFERENCES `staff_profiles` (`id`);

ALTER TABLE `fines` ADD FOREIGN KEY (`loan_id`) REFERENCES `loans` (`id`);

ALTER TABLE `publishers` ADD FOREIGN KEY (`address_id`) REFERENCES `addresses` (`id`);

ALTER TABLE `fines` ADD FOREIGN KEY (`fine_policy_id`) REFERENCES `fine_policies` (`id`);

ALTER TABLE `book_tag_mappings` ADD FOREIGN KEY (`book_id`) REFERENCES `books` (`id`);

ALTER TABLE `copies` ADD FOREIGN KEY (`book_id`) REFERENCES `books` (`id`);

ALTER TABLE `staff_profiles` ADD FOREIGN KEY (`library_id`) REFERENCES `libraries` (`id`);

ALTER TABLE `reservations` ADD FOREIGN KEY (`book_id`) REFERENCES `books` (`id`);

ALTER TABLE `reservations` ADD FOREIGN KEY (`membership_id`) REFERENCES `memberships` (`id`);

ALTER TABLE `suppliers` ADD FOREIGN KEY (`address_id`) REFERENCES `addresses` (`id`);

ALTER TABLE `reviews` ADD FOREIGN KEY (`book_id`) REFERENCES `books` (`id`);

SET FOREIGN_KEY_CHECKS=1;
