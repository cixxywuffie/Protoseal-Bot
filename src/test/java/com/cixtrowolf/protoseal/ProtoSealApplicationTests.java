package com.cixtrowolf.protoseal;

import com.cixtrowolf.protoseal.listeners.ConsentOwnerButtonListener;
import com.cixtrowolf.protoseal.listeners.ConsentRestraintButtonListener;
import com.cixtrowolf.protoseal.listeners.GlobalCommandRegistrar;
import com.cixtrowolf.protoseal.listeners.GuildDeleteListener;
import com.cixtrowolf.protoseal.listeners.GagSpeechListener;
import com.cixtrowolf.protoseal.listeners.PermalockConfirmationListener;
import com.cixtrowolf.protoseal.listeners.SlashCommandListener;
import com.cixtrowolf.protoseal.listeners.MemberLeaveListener;
import com.cixtrowolf.protoseal.listeners.ToySuitButtonListener;
import com.cixtrowolf.protoseal.speech.GagOriginalRevealService;
import discord4j.core.GatewayDiscordClient;
import discord4j.rest.RestClient;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(properties = {
		"bot.token=context-test-token",
		"spring.datasource.url=jdbc:h2:mem:context-test;DB_CLOSE_DELAY=-1",
		"spring.jpa.hibernate.ddl-auto=create-drop"
})
class ProtoSealApplicationTests {

	@MockitoBean
	private GatewayDiscordClient gatewayDiscordClient;

	@MockitoBean
	private RestClient restClient;

	@MockitoBean
	private SlashCommandListener slashCommandListener;

	@MockitoBean
	private ConsentOwnerButtonListener consentOwnerButtonListener;

	@MockitoBean
	private ConsentRestraintButtonListener consentRestraintButtonListener;

	@MockitoBean
	private PermalockConfirmationListener permalockConfirmationListener;

	@MockitoBean
	private ToySuitButtonListener toySuitButtonListener;

	@MockitoBean
	private MemberLeaveListener memberLeaveListener;

	@MockitoBean
	private GuildDeleteListener guildDeleteListener;

	@MockitoBean
	private GagSpeechListener gagSpeechListener;

	@MockitoBean
	private GagOriginalRevealService gagOriginalRevealService;

	@MockitoBean
	private GlobalCommandRegistrar globalCommandRegistrar;

	@Test
	void contextLoads() {
	}

}
