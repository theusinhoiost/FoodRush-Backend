package com.foodrush.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.foodrush.api.dto.request.MenuItemRequestDTO;
import com.foodrush.api.dto.request.MenuItemSizeRequestDTO;
import com.foodrush.api.dto.request.OrderCreateRequestDTO;
import com.foodrush.api.dto.request.OrderItemComplementRequestDTO;
import com.foodrush.api.dto.request.OrderItemRequestDTO;
import com.foodrush.api.dto.response.MenuItemResponseDTO;
import com.foodrush.api.dto.response.OrderResponseDTO;
import com.foodrush.api.enums.ComplementGroupType;
import com.foodrush.api.enums.MenuCategory;
import com.foodrush.api.enums.OrderPaymentMethod;
import com.foodrush.api.enums.PizzaPricingRule;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.ComplementGroup;
import com.foodrush.api.model.ComplementItem;
import com.foodrush.api.model.MenuItem;
import com.foodrush.api.model.MenuItemSize;
import com.foodrush.api.model.Order;
import com.foodrush.api.model.Restaurant;
import com.foodrush.api.model.User;
import com.foodrush.api.producer.OrderEventProducer;
import com.foodrush.api.repository.ComplementItemRepository;
import com.foodrush.api.repository.MenuItemRepository;
import com.foodrush.api.repository.MenuItemSizeRepository;
import com.foodrush.api.repository.OrderRepository;
import com.foodrush.api.repository.RestaurantRepository;
import com.foodrush.api.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PizzaAndCategoryOrderTest {

  @Mock private OrderRepository orderRepository;
  @Mock private UserRepository userRepository;
  @Mock private RestaurantRepository restaurantRepository;
  @Mock private MenuItemRepository menuItemRepository;
  @Mock private MenuItemSizeRepository menuItemSizeRepository;
  @Mock private ComplementItemRepository complementItemRepository;
  @Mock private OrderEventProducer orderEventProducer;
  @Mock private DeliveryCalculationService deliveryCalculationService;
  @Mock private PaymentRefundService paymentRefundService;
  @Mock private StorageService storageService;

  private OrderService orderService;
  private MenuService menuService;

  private User customer;
  private User owner;
  private Restaurant pizzeria;

  @BeforeEach
  void setUp() {
    orderService = new OrderService(
        orderRepository,
        userRepository,
        restaurantRepository,
        menuItemRepository,
        menuItemSizeRepository,
        complementItemRepository,
        orderEventProducer,
        deliveryCalculationService,
        paymentRefundService
    );
    menuService = new MenuService(
        menuItemRepository,
        menuItemSizeRepository,
        restaurantRepository,
        storageService
    );

    customer = new User();
    customer.setId(UUID.randomUUID());
    customer.setName("Matheus Cliente");
    customer.setEmail("cliente@foodrush.com");

    owner = new User();
    owner.setId(UUID.randomUUID());
    owner.setName("Marina Pizzaria");
    owner.setEmail("pizzaria@foodrush.com");

    pizzeria = new Restaurant();
    pizzeria.setId(UUID.randomUUID());
    pizzeria.setOwner(owner);
    pizzeria.setTradeName("Pizzaria Bella Napoli");
    pizzeria.setBaseDeliveryFee(new BigDecimal("8.00"));
    pizzeria.setLatitude(new BigDecimal("-23.55"));
    pizzeria.setLongitude(new BigDecimal("-46.66"));
    pizzeria.setIsOpen(true);
    pizzeria.setMpCollectorId("COLLECTOR_PIZZA");
    pizzeria.setMpConnected(true);
  }

  @Test
  @DisplayName("Should price half-and-half pizza by HIGHEST_PRICE plus crust and format 1/2 flavor names")
  void shouldCalculatePizzaWithHighestPriceAndCrust() {
    PizzaFixture fx = buildPizzaFixture(PizzaPricingRule.HIGHEST_PRICE, 2);

    OrderCreateRequestDTO request = new OrderCreateRequestDTO(
        customer.getId(),
        pizzeria.getId(),
        "Rua Augusta, 1500",
        null,
        List.of(new OrderItemRequestDTO(
            fx.pizza.getId(),
            fx.sizeGrande.getId(),
            1,
            List.of(
                new OrderItemComplementRequestDTO(fx.calabresa.getId(), 1),
                new OrderItemComplementRequestDTO(fx.camarao.getId(), 1),
                new OrderItemComplementRequestDTO(fx.bordaCatupiry.getId(), 1)
            ),
            "  Sem cebola na metade Calabresa  "
        )),
        OrderPaymentMethod.CARD_ON_DELIVERY,
        null
    );

    OrderResponseDTO response = orderService.create(request);

    // max(54.90, 79.90) = 79.90 + 12.00 (borda) = 91.90 subtotal; + 8.00 delivery = 99.90
    assertThat(response.subtotal()).isEqualByComparingTo("91.90");
    assertThat(response.total()).isEqualByComparingTo("99.90");
    assertThat(response.items().get(0).notes()).isEqualTo("Sem cebola na metade Calabresa");
    assertThat(response.items().get(0).complements())
        .extracting("name")
        .containsExactly("1/2 Calabresa", "1/2 Camarão", "Borda de Catupiry");
  }

  @Test
  @DisplayName("Should price half-and-half pizza by AVERAGE_PRICE when configured")
  void shouldCalculatePizzaWithAveragePrice() {
    PizzaFixture fx = buildPizzaFixture(PizzaPricingRule.AVERAGE_PRICE, 2);

    OrderCreateRequestDTO request = new OrderCreateRequestDTO(
        customer.getId(),
        pizzeria.getId(),
        "Rua Augusta, 1500",
        null,
        List.of(new OrderItemRequestDTO(
            fx.pizza.getId(),
            fx.sizeGrande.getId(),
            1,
            List.of(
                new OrderItemComplementRequestDTO(fx.calabresa.getId(), 1),
                new OrderItemComplementRequestDTO(fx.camarao.getId(), 1)
            )
        )),
        OrderPaymentMethod.CARD_ON_DELIVERY,
        null
    );

    OrderResponseDTO response = orderService.create(request);

    // avg(54.90, 79.90) = 67.40 subtotal; + 8.00 delivery = 75.40
    assertThat(response.subtotal()).isEqualByComparingTo("67.40");
    assertThat(response.total()).isEqualByComparingTo("75.40");
  }

  @Test
  @DisplayName("Should reject pizza order exceeding size maxFlavors limit")
  void shouldRejectExceedingMaxFlavors() {
    PizzaFixture fx = buildPizzaFixture(PizzaPricingRule.HIGHEST_PRICE, 1);

    OrderCreateRequestDTO request = new OrderCreateRequestDTO(
        customer.getId(),
        pizzeria.getId(),
        "Rua Augusta, 1500",
        null,
        List.of(new OrderItemRequestDTO(
            fx.pizza.getId(),
            fx.sizeGrande.getId(),
            1,
            List.of(
                new OrderItemComplementRequestDTO(fx.calabresa.getId(), 1),
                new OrderItemComplementRequestDTO(fx.camarao.getId(), 1)
            )
        )),
        OrderPaymentMethod.CARD_ON_DELIVERY,
        null
    );

    assertThatThrownBy(() -> orderService.create(request))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("allows at most 1 flavor(s)");
  }

  @Test
  @DisplayName("Should create normal DRINK menu item with category and alcoholic flag")
  void shouldCreateDrinkMenuItem() {
    when(restaurantRepository.findById(pizzeria.getId())).thenReturn(Optional.of(pizzeria));
    when(menuItemRepository.save(any(MenuItem.class))).thenAnswer(inv -> {
      MenuItem item = inv.getArgument(0);
      item.setId(UUID.randomUUID());
      return item;
    });

    MenuItemRequestDTO dto = new MenuItemRequestDTO(
        "Cerveja Artesanal IPA",
        "Long neck 355ml bem gelada",
        new BigDecimal("14.90"),
        true,
        List.of(new MenuItemSizeRequestDTO("355ml", new BigDecimal("14.90"), 30, true)),
        List.of(),
        MenuCategory.DRINK,
        null,
        true
    );

    MenuItemResponseDTO created = menuService.create(pizzeria.getId(), dto, owner.getEmail());

    assertThat(created.category()).isEqualTo(MenuCategory.DRINK);
    assertThat(created.alcoholic()).isTrue();
    assertThat(created.name()).isEqualTo("Cerveja Artesanal IPA");
  }

  private PizzaFixture buildPizzaFixture(PizzaPricingRule rule, int maxFlavors) {
    MenuItem pizza = MenuItem.builder()
        .id(UUID.randomUUID())
        .restaurant(pizzeria)
        .name("Pizza Artesanal")
        .basePrice(new BigDecimal("54.90"))
        .available(true)
        .category(MenuCategory.PIZZA)
        .pizzaPricingRule(rule)
        .build();

    MenuItemSize sizeGrande = MenuItemSize.builder()
        .id(UUID.randomUUID())
        .menuItem(pizza)
        .name("Grande (8 fatias)")
        .price(new BigDecimal("54.90"))
        .stockQuantity(20)
        .maxFlavors(maxFlavors)
        .slices(8)
        .available(true)
        .build();

    ComplementGroup flavorGroup = ComplementGroup.builder()
        .id(UUID.randomUUID())
        .menuItem(pizza)
        .name("Sabores")
        .required(true)
        .minQuantity(1)
        .maxQuantity(maxFlavors)
        .groupType(ComplementGroupType.FLAVOR)
        .build();

    ComplementGroup crustGroup = ComplementGroup.builder()
        .id(UUID.randomUUID())
        .menuItem(pizza)
        .name("Borda")
        .required(false)
        .minQuantity(0)
        .maxQuantity(1)
        .groupType(ComplementGroupType.CRUST)
        .build();

    ComplementItem calabresa = ComplementItem.builder()
        .id(UUID.randomUUID())
        .group(flavorGroup)
        .name("Calabresa")
        .price(new BigDecimal("54.90"))
        .available(true)
        .build();

    ComplementItem camarao = ComplementItem.builder()
        .id(UUID.randomUUID())
        .group(flavorGroup)
        .name("Camarão")
        .price(new BigDecimal("79.90"))
        .available(true)
        .build();

    ComplementItem bordaCatupiry = ComplementItem.builder()
        .id(UUID.randomUUID())
        .group(crustGroup)
        .name("Borda de Catupiry")
        .price(new BigDecimal("12.00"))
        .available(true)
        .build();

    flavorGroup.setItems(List.of(calabresa, camarao));
    crustGroup.setItems(List.of(bordaCatupiry));
    pizza.setSizes(List.of(sizeGrande));
    pizza.setComplementGroups(List.of(flavorGroup, crustGroup));

    when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));
    when(restaurantRepository.findById(pizzeria.getId())).thenReturn(Optional.of(pizzeria));
    when(menuItemRepository.findById(pizza.getId())).thenReturn(Optional.of(pizza));
    when(menuItemSizeRepository.findByIdWithPessimisticLock(sizeGrande.getId())).thenReturn(Optional.of(sizeGrande));
    when(complementItemRepository.findById(calabresa.getId())).thenReturn(Optional.of(calabresa));
    when(complementItemRepository.findById(camarao.getId())).thenReturn(Optional.of(camarao));
    org.mockito.Mockito.lenient().when(complementItemRepository.findById(bordaCatupiry.getId())).thenReturn(Optional.of(bordaCatupiry));
    org.mockito.Mockito.lenient().when(orderRepository.save(any(Order.class))).thenAnswer(inv -> {
      Order o = inv.getArgument(0);
      o.setId(UUID.randomUUID());
      return o;
    });

    return new PizzaFixture(pizza, sizeGrande, calabresa, camarao, bordaCatupiry);
  }

  private record PizzaFixture(
      MenuItem pizza,
      MenuItemSize sizeGrande,
      ComplementItem calabresa,
      ComplementItem camarao,
      ComplementItem bordaCatupiry
  ) {}
}
